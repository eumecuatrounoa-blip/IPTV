import Foundation

/// Guía de programación (EPG). Xtream: get_short_epg por canal. M3U: archivo XMLTV (.xml o .xml.gz), guardado 12 horas.
actor Guia {
    static let shared = Guia()

    private var cortas: [String: (Date, [Programa])] = [:]
    private var xmlLista: String?
    private var xmlHora = Date.distantPast
    private var programas: [String: [Programa]] = [:]
    private var alias: [String: String] = [:]
    private var cargandoXml: Task<Void, Never>?

    /// Copia sin esperar, para pintar al momento (solo Xtream).
    static var rapidas: [String: [Programa]] = [:]
    private static let cerrojo = NSLock()

    static func disponible(_ l: Lista) -> Bool { l.esXtream || !l.epg.trimmingCharacters(in: .whitespaces).isEmpty }

    static func rapida(_ l: Lista, _ item: Item) -> [Programa]? {
        cerrojo.lock(); defer { cerrojo.unlock() }
        guard let ps = rapidas["\(l.id)|\(item.id)"] else { return nil }
        let ahora = Date()
        return ps.filter { $0.fin > ahora }
    }

    static func actual(_ ps: [Programa]?) -> Programa? {
        let ahora = Date()
        return ps?.first { $0.inicio <= ahora && $0.fin > ahora }
    }

    static func siguiente(_ ps: [Programa]?) -> Programa? {
        let ahora = Date()
        let a = actual(ps)
        let desde = (a?.fin ?? ahora).addingTimeInterval(-60)
        return ps?.first { $0 != a && $0.inicio >= desde }
    }

    func olvidar(_ id: String) {
        cortas = cortas.filter { !$0.key.hasPrefix("\(id)|") }
        if xmlLista == id { xmlLista = nil; programas = [:]; alias = [:] }
    }

    /// Programas de un canal desde ahora.
    func de(_ l: Lista, _ item: Item) async -> [Programa] {
        let ahora = Date()
        var todos: [Programa] = []
        if l.esXtream { todos = await corta(l, item.id) } else { todos = await delXml(l, item) }
        return todos.filter { $0.fin > ahora }.sorted { $0.inicio < $1.inicio }
    }

    private func b64(_ s: String) -> String {
        guard let d = Data(base64Encoded: s, options: .ignoreUnknownCharacters), let t = String(data: d, encoding: .utf8) else { return s }
        return t
    }

    private func corta(_ l: Lista, _ streamId: String) async -> [Programa] {
        let clave = "\(l.id)|\(streamId)"
        if let c = cortas[clave], Date().timeIntervalSince(c.0) < 15 * 60 { return c.1 }
        var ps: [Programa] = []
        do {
            let o = try await Fuente.json(Fuente.api(l, "get_short_epg", "&stream_id=\(streamId)&limit=12"), agente: Fuente.agente(l))
            let arr = (o as? [String: Any])?["epg_listings"] as? [[String: Any]] ?? []
            for p in arr {
                guard let ini = Double(Fuente.str(p["start_timestamp"])), let fin = Double(Fuente.str(p["stop_timestamp"])) else { continue }
                ps.append(Programa(inicio: Date(timeIntervalSince1970: ini), fin: Date(timeIntervalSince1970: fin),
                                   titulo: b64(Fuente.str(p["title"])), desc: b64(Fuente.str(p["description"]))))
            }
        } catch {
            if Task.isCancelled { return [] }
        }
        cortas[clave] = (Date(), ps)
        Guia.guardarRapida(clave, ps)
        return ps
    }

    private static func guardarRapida(_ clave: String, _ ps: [Programa]) {
        cerrojo.lock(); rapidas[clave] = ps; cerrojo.unlock()
    }

    private func delXml(_ l: Lista, _ item: Item) async -> [Programa] {
        if l.epg.trimmingCharacters(in: .whitespaces).isEmpty { return [] }
        if xmlLista != l.id || Date().timeIntervalSince(xmlHora) > 12 * 3600 {
            if let t = cargandoXml { await t.value } else {
                let t = Task { await self.cargarXml(l) }
                cargandoXml = t
                await t.value
                cargandoXml = nil
            }
        }
        let clave: String?
        if !item.epg.isEmpty, programas[item.epg] != nil { clave = item.epg }
        else { clave = alias[Texto.normalizar(item.epg)] ?? alias[Texto.normalizar(item.nombre)] }
        let ps = clave.flatMap { programas[$0] } ?? []
        Guia.guardarRapida("\(l.id)|\(item.id)", ps)
        return ps
    }

    private func cargarXml(_ l: Lista) async {
        let archivo = Cache.carpeta.appendingPathComponent("guia_\(l.id).xml")
        var data: Data? = nil
        if let at = try? FileManager.default.attributesOfItem(atPath: archivo.path), let f = at[.modificationDate] as? Date,
           Date().timeIntervalSince(f) < 12 * 3600 {
            data = try? Data(contentsOf: archivo)
        }
        if data == nil {
            if var d = try? await Fuente.leerDatos(l.epg.trimmingCharacters(in: .whitespaces), agente: Fuente.agente(l), espera: 120) {
                if d.count > 2, d[0] == 0x1f, d[1] == 0x8b, let x = Gzip.descomprimir(d) { d = x }
                try? d.write(to: archivo, options: .atomic)
                data = d
            }
        }
        guard let data else { return }
        let lector = LectorXMLTV()
        let p = XMLParser(data: data)
        p.delegate = lector
        p.parse()
        programas = lector.programas.mapValues { $0.sorted { $0.inicio < $1.inicio } }
        var al: [String: String] = [:]
        for (id, nombres) in lector.nombres {
            al[Texto.normalizar(id)] = id
            for n in nombres { al[Texto.normalizar(n)] = id }
        }
        alias = al
        xmlLista = l.id
        xmlHora = Date()
    }
}

/// Lee un XMLTV: <channel id><display-name/></channel> y <programme start stop channel><title/><desc/></programme>.
final class LectorXMLTV: NSObject, XMLParserDelegate {
    var programas: [String: [Programa]] = [:]
    var nombres: [String: [String]] = [:]
    private var canal = ""
    private var inicio: Date?
    private var fin: Date?
    private var titulo = ""
    private var desc = ""
    private var texto = ""
    private var enPrograma = false
    private var enCanal = false
    private let ahora = Date()
    private let formato: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyyMMddHHmmss Z"
        return f
    }()
    private let formatoSinZona: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "UTC")
        f.dateFormat = "yyyyMMddHHmmss"
        return f
    }()

    private func fecha(_ s: String?) -> Date? {
        guard let s = s?.trimmingCharacters(in: .whitespaces), !s.isEmpty else { return nil }
        return formato.date(from: s) ?? formatoSinZona.date(from: String(s.prefix(14)))
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        texto = ""
        switch elementName {
        case "programme":
            enPrograma = true
            canal = attributeDict["channel"] ?? ""
            inicio = fecha(attributeDict["start"])
            fin = fecha(attributeDict["stop"])
            titulo = ""; desc = ""
        case "channel":
            enCanal = true
            canal = attributeDict["id"] ?? ""
        default: break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) { texto += string }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        let t = texto.trimmingCharacters(in: .whitespacesAndNewlines)
        switch elementName {
        case "title" where enPrograma: if titulo.isEmpty { titulo = t }
        case "desc" where enPrograma: if desc.isEmpty { desc = t }
        case "display-name" where enCanal: if !t.isEmpty { nombres[canal, default: []].append(t) }
        case "programme":
            enPrograma = false
            if let i = inicio, let f = fin, f > ahora, i < ahora.addingTimeInterval(36 * 3600) {
                programas[canal, default: []].append(Programa(inicio: i, fin: f, titulo: titulo, desc: desc))
            }
        case "channel": enCanal = false
        default: break
        }
        texto = ""
    }
}

/// Descompresión gzip con la librería del sistema (zlib).
enum Gzip {
    static func descomprimir(_ d: Data) -> Data? {
        // Cabecera gzip mínima de 10 bytes; se salta el nombre de archivo si lo lleva.
        guard d.count > 18 else { return nil }
        let bytes = [UInt8](d)
        var i = 10
        let flags = bytes[3]
        if flags & 0x04 != 0 { guard i + 2 <= bytes.count else { return nil }; i += 2 + Int(bytes[i]) + Int(bytes[i + 1]) << 8 }
        if flags & 0x08 != 0 { while i < bytes.count && bytes[i] != 0 { i += 1 }; i += 1 }
        if flags & 0x10 != 0 { while i < bytes.count && bytes[i] != 0 { i += 1 }; i += 1 }
        if flags & 0x02 != 0 { i += 2 }
        guard i < bytes.count - 8 else { return nil }
        let cuerpo = Data(bytes[i..<(bytes.count - 8)])
        return try? (cuerpo as NSData).decompressed(using: .zlib) as Data
    }
}
