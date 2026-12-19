import Foundation

struct ErrorIPTV: LocalizedError {
    let mensaje: String
    init(_ m: String) { mensaje = m }
    var errorDescription: String? { mensaje }
}

/// Descarga de listas: servidores Xtream Codes (player_api.php) y listas M3U.
enum Fuente {
    /// Por defecto la app se identifica como VLC, que es lo que más servidores aceptan.
    static let agentePorDefecto = "VLC/3.0.20 LibVLC/3.0.20"

    static let agentes: [(String, String)] = [
        ("VLC (por defecto)", ""),
        ("Reproductor IPTV", "ReproductorIPTV/1.0"),
        ("Navegador (Safari)", "Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"),
        ("OkHttp (genérico de Android)", "okhttp/4.12.0"),
    ]

    static let sesion: URLSession = {
        let c = URLSessionConfiguration.default
        c.timeoutIntervalForRequest = 60
        c.timeoutIntervalForResource = 300
        c.httpMaximumConnectionsPerHost = 4
        c.requestCachePolicy = .reloadIgnoringLocalCacheData
        return URLSession(configuration: c)
    }()

    static func agente(_ l: Lista) -> String { l.agente.trimmingCharacters(in: .whitespaces).isEmpty ? agentePorDefecto : l.agente }

    static func base(_ l: Lista) -> String {
        var s = l.servidor.trimmingCharacters(in: .whitespacesAndNewlines)
        while s.hasSuffix("/") { s.removeLast() }
        let m = s.lowercased()
        return m.hasPrefix("http://") || m.hasPrefix("https://") ? s : "http://" + s
    }

    static func cod(_ s: String) -> String {
        var permitidos = CharacterSet.urlQueryAllowed
        permitidos.remove(charactersIn: "&=+?/#")
        return s.addingPercentEncoding(withAllowedCharacters: permitidos) ?? s
    }

    static func api(_ l: Lista, _ accion: String?, _ extra: String = "") -> String {
        base(l) + "/player_api.php?username=" + cod(l.usuario) + "&password=" + cod(l.clave) +
            (accion != nil ? "&action=\(accion!)" : "") + extra
    }

    private static func ruta(_ l: Lista, _ tipo: String) -> String {
        base(l) + "/" + tipo + "/" + cod(l.usuario) + "/" + cod(l.clave) + "/"
    }

    /// Dirección para reproducir un elemento. sec: "tv", "pelis" o "episodio".
    static func url(_ l: Lista, _ sec: String, _ it: Item) -> String {
        if l.tipo == "m3u" { return it.url }
        switch sec {
        case "pelis": return ruta(l, "movie") + it.id + "." + (it.ext.isEmpty ? "mp4" : it.ext)
        case "episodio": return ruta(l, "series") + it.id + "." + (it.ext.isEmpty ? "mp4" : it.ext)
        default: return ruta(l, "live") + it.id + "." + l.formato
        }
    }

    static func leerDatos(_ direccion: String, agente: String = agentePorDefecto, espera: TimeInterval = 90) async throws -> Data {
        guard let u = URL(string: direccion) else { throw ErrorIPTV("Dirección no válida") }
        var req = URLRequest(url: u, timeoutInterval: espera)
        req.setValue(agente, forHTTPHeaderField: "User-Agent")
        req.setValue("*/*", forHTTPHeaderField: "Accept")
        let (data, resp) = try await sesion.data(for: req)
        let codigo = (resp as? HTTPURLResponse)?.statusCode ?? 200
        if codigo == 403 {
            throw ErrorIPTV("El servidor ha denegado el acceso (error 403).\n\nPrueba otra opción en Editar lista → «Identificarse como».")
        }
        if codigo != 200 { throw ErrorIPTV("El servidor respondió con el código \(codigo).") }
        return data
    }

    static func leer(_ direccion: String, agente: String = agentePorDefecto) async throws -> String {
        let d = try await leerDatos(direccion, agente: agente)
        return String(data: d, encoding: .utf8) ?? String(decoding: d, as: UTF8.self)
    }

    static func json(_ direccion: String, agente: String) async throws -> Any {
        let d = try await leerDatos(direccion, agente: agente)
        return try JSONSerialization.jsonObject(with: d, options: [.fragmentsAllowed])
    }

    /// Texto de un valor JSON (los servidores mandan números o textos indistintamente).
    static func str(_ v: Any?) -> String {
        switch v {
        case let s as String: return s == "null" ? "" : s
        case let n as NSNumber: return n.stringValue
        default: return ""
        }
    }

    static func descargar(_ l: Lista, _ sec: String) async throws -> Contenido {
        if l.tipo == "m3u" { return try await m3u(l) }
        return try await xtream(l, sec)
    }

    private static func infoUsuario(_ l: Lista) async throws -> [String: Any] {
        let o: Any
        do { o = try await json(api(l, nil), agente: agente(l)) } catch let e as ErrorIPTV { throw e } catch {
            if (error as NSError).domain == NSCocoaErrorDomain { throw ErrorIPTV("El servidor no parece un servidor Xtream") }
            throw ErrorIPTV("No se puede conectar con el servidor: \(error.localizedDescription)")
        }
        guard let d = o as? [String: Any], let u = d["user_info"] as? [String: Any] else { throw ErrorIPTV("El servidor no parece un servidor Xtream") }
        return u
    }

    /// Conexiones en uso y máximas de una cuenta Xtream, o nil si no se sabe.
    static func conexiones(_ l: Lista) async -> (enUso: Int, maximo: Int)? {
        guard l.esXtream, let u = try? await infoUsuario(l) else { return nil }
        guard let a = Int(str(u["active_cons"]).trimmingCharacters(in: .whitespaces)),
              let m = Int(str(u["max_connections"]).trimmingCharacters(in: .whitespaces)), m > 0 else { return nil }
        return (a, m)
    }

    /// Caducidad de la cuenta en segundos desde 1970 (0 = no caduca), o nil si no se sabe.
    static func caducidad(_ l: Lista) async -> Double? {
        guard l.esXtream, let u = try? await infoUsuario(l) else { return nil }
        let e = str(u["exp_date"]).trimmingCharacters(in: .whitespaces)
        let v: Double = (e.isEmpty || e == "0") ? 0 : (Double(e) ?? -1)
        if v < 0 { return nil }
        Almacen.ponerCaducidad(l.id, v)
        return v
    }

    static func textoCaducidad(_ v: Double?) -> (String, Bool)? {
        guard let v else { return nil }
        if v == 0 { return ("Sin caducidad", false) }
        let fecha = Date(timeIntervalSince1970: v)
        let f = DateFormatter()
        f.locale = Locale(identifier: "es_ES")
        f.dateFormat = "d 'de' MMMM 'de' yyyy"
        let dias = Int(ceil(fecha.timeIntervalSinceNow / 86400))
        if dias < 0 { return ("Caducada el \(f.string(from: fecha))", true) }
        if dias == 0 { return ("Caduca hoy", true) }
        if dias <= 15 { return ("Caduca el \(f.string(from: fecha)) · quedan \(dias) días", true) }
        return ("Caduca el \(f.string(from: fecha))", false)
    }

    private static func xtream(_ l: Lista, _ sec: String) async throws -> Contenido {
        let u = try await infoUsuario(l)
        if Int(str(u["auth"])) != 1 { throw ErrorIPTV("Usuario o contraseña incorrectos") }
        if str(u["status"]).lowercased() == "expired" { throw ErrorIPTV("La suscripción ha caducado") }
        let (accionGrupos, accionItems): (String, String) = {
            switch sec {
            case "pelis": return ("get_vod_categories", "get_vod_streams")
            case "series": return ("get_series_categories", "get_series")
            default: return ("get_live_categories", "get_live_streams")
            }
        }()
        let cats = (try await json(api(l, accionGrupos), agente: agente(l))) as? [[String: Any]] ?? []
        var grupos = cats.map { Grupo(id: str($0["category_id"]), nombre: str($0["category_name"]).isEmpty ? "Sin nombre" : str($0["category_name"])) }
        let ids = Set(grupos.map { $0.id })
        let lista = (try await json(api(l, accionItems), agente: agente(l))) as? [[String: Any]] ?? []
        var items: [Item] = []
        items.reserveCapacity(lista.count)
        var fondos: [String: String] = [:]
        var sinGrupo = false
        for o in lista {
            var g = str(o["category_id"])
            if !ids.contains(g) { g = ""; sinGrupo = true }
            let id = sec == "series" ? str(o["series_id"]) : str(o["stream_id"])
            if id.isEmpty { continue }
            let ext = sec == "pelis" ? (str(o["container_extension"]).isEmpty ? "mp4" : str(o["container_extension"])) : ""
            let epg = sec == "tv" ? str(o["epg_channel_id"]) : ""
            let logo = sec == "series" ? str(o["cover"]) : str(o["stream_icon"])
            var nota = 0.0
            if sec != "tv" {
                if let r = Double(str(o["rating"]).replacingOccurrences(of: ",", with: ".")), r > 0 { nota = r }
                else if let r = Double(str(o["rating_5based"]).replacingOccurrences(of: ",", with: ".")) { nota = r * 2 }
            }
            if sec == "series" { let f = Fondos.primera(o["backdrop_path"]); if !f.isEmpty { fondos[id] = f } }
            let nombre = str(o["name"]).isEmpty ? "Sin título" : str(o["name"])
            items.append(Item(id: id, nombre: nombre, grupoId: g, epg: epg, ext: ext, logo: logo, nota: min(max(nota, 0), 10)))
        }
        if sinGrupo { grupos.append(Grupo(id: "", nombre: "Sin grupo")) }
        await Fondos.shared.ponerVarios(l.id, sec, fondos)
        return Contenido(grupos: grupos, items: items)
    }

    /// Temporadas y episodios de una serie Xtream.
    static func serie(_ l: Lista, _ serieId: String) async throws -> FichaSerie {
        guard let o = try await json(api(l, "get_series_info", "&series_id=\(serieId)"), agente: agente(l)) as? [String: Any] else {
            throw ErrorIPTV("No se ha podido leer la serie")
        }
        let info = o["info"] as? [String: Any] ?? [:]
        let rating = str(info["rating"])
        let datos = [String(str(info["releaseDate"]).prefix(4)), str(info["genre"]), (!rating.isEmpty && rating != "0") ? "★ \(rating)" : ""]
            .filter { !$0.isEmpty }.joined(separator: "  ·  ")
        var temporadas: [Temporada] = []
        func leer(_ numero: String, _ arr: [[String: Any]]) {
            var eps: [Item] = []
            for (i, e) in arr.enumerated() {
                let n = str(e["episode_num"]).isEmpty ? String(i + 1) : str(e["episode_num"])
                let t = limpiarTitulo(str(e["title"]), n)
                let inf = e["info"] as? [String: Any]
                let ext = str(e["container_extension"]).isEmpty ? "mp4" : str(e["container_extension"])
                eps.append(Item(id: str(e["id"]), nombre: "T\(numero) · E\(n)  \(t)", grupoId: numero, ext: ext,
                                logo: str(inf?["movie_image"]), num: n, titulo: t, desc: str(inf?["plot"]), dur: duracion(inf)))
            }
            if !eps.isEmpty { temporadas.append(Temporada(numero: numero, episodios: eps)) }
        }
        if let eps = o["episodes"] as? [String: Any] {
            for k in eps.keys.sorted(by: { (Int($0) ?? Int.max) < (Int($1) ?? Int.max) }) {
                if let arr = eps[k] as? [[String: Any]] { leer(k, arr) }
            }
        } else if let eps = o["episodes"] as? [[[String: Any]]] {
            for (i, arr) in eps.enumerated() {
                let num = arr.first.map { str($0["season"]) }.flatMap { $0.isEmpty ? nil : $0 } ?? String(i + 1)
                leer(num, arr)
            }
        }
        return FichaSerie(sinopsis: str(info["plot"]), portada: str(info["cover"]), fondo: Fondos.primera(info["backdrop_path"]),
                          datos: datos, temporadas: temporadas)
    }

    /// "Mi serie - S01E03 - El viaje" -> "El viaje". Si no queda nada, "Episodio 3".
    private static func limpiarTitulo(_ t: String, _ n: String) -> String {
        let sinCodigo = Texto.reemplazar(t, "(?i).*?s\\d{1,2}\\s*e\\d{1,3}\\s*[-–:]?\\s*").trimmingCharacters(in: .whitespaces)
        let r = (!sinCodigo.isEmpty && sinCodigo != t) ? sinCodigo : t.trimmingCharacters(in: .whitespaces)
        return r.isEmpty ? "Episodio \(n)" : r
    }

    private static func duracion(_ inf: [String: Any]?) -> String {
        guard let inf else { return "" }
        var seg = Int(str(inf["duration_secs"])) ?? 0
        if seg <= 0 {
            let p = str(inf["duration"]).split(separator: ":").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }
            if p.count == 3 { seg = p[0] * 3600 + p[1] * 60 + p[2] }
        }
        if seg <= 0 { return "" }
        let min = (seg + 30) / 60
        return min >= 60 ? "\(min / 60) h " + String(format: "%02d", min % 60) + " min" : "\(min) min"
    }

    private static func atributo(_ linea: String, _ clave: String) -> String? {
        Texto.grupo(linea, "\(clave)=\"([^\"]*)\"", opciones: .caseInsensitive)
    }

    /// Lista M3U: #EXTINF con group-title, tvg-id y el enlace en la línea siguiente.
    private static func m3u(_ l: Lista) async throws -> Contenido {
        let texto = try await leer(l.url.trimmingCharacters(in: .whitespacesAndNewlines), agente: agente(l))
        guard texto.trimmingCharacters(in: .whitespacesAndNewlines).hasPrefix("#EXTM3U") else { throw ErrorIPTV("El enlace no es una lista M3U") }
        var grupos: [Grupo] = []
        var vistos = Set<String>()
        var items: [Item] = []
        var usados: [String: Int] = [:]
        var epg: String? = nil
        var nombre: String? = nil
        var grupo = "", tvgId = "", logo = ""
        var extgrp: String? = nil
        for bruta in texto.components(separatedBy: .newlines) {
            let linea = bruta.trimmingCharacters(in: .whitespaces)
            if linea.hasPrefix("#EXTM3U") {
                epg = atributo(linea, "url-tvg") ?? atributo(linea, "x-tvg-url")
            } else if linea.hasPrefix("#EXTINF") {
                let ultimaComilla = linea.range(of: "\"", options: .backwards)?.upperBound ?? linea.startIndex
                if let coma = linea[ultimaComilla...].firstIndex(of: ",") ?? linea.firstIndex(of: ",") {
                    nombre = String(linea[linea.index(after: coma)...]).trimmingCharacters(in: .whitespaces)
                } else { nombre = "Canal" }
                grupo = atributo(linea, "group-title") ?? ""
                tvgId = atributo(linea, "tvg-id") ?? ""
                logo = atributo(linea, "tvg-logo") ?? ""
            } else if linea.hasPrefix("#EXTGRP:") {
                extgrp = String(linea.dropFirst(8)).trimmingCharacters(in: .whitespaces)
            } else if !linea.isEmpty, !linea.hasPrefix("#"), let n = nombre {
                let g = grupo.isEmpty ? (extgrp ?? "") : grupo
                if !vistos.contains(g) { vistos.insert(g); grupos.append(Grupo(id: g, nombre: g.isEmpty ? "Sin grupo" : g)) }
                let base = "\(g)|\(n)"
                let k = (usados[base] ?? 0) + 1
                usados[base] = k
                items.append(Item(id: k == 1 ? base : "\(base)#\(k)", nombre: n, grupoId: g, url: linea, epg: tvgId, logo: logo))
                nombre = nil
            }
        }
        if items.isEmpty { throw ErrorIPTV("La lista no tiene canales") }
        return Contenido(grupos: grupos, items: items, epg: epg)
    }
}
