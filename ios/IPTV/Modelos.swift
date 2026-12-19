import Foundation

/// Una lista: cuenta Xtream (servidor, usuario, clave) o lista M3U (url y guía EPG opcional).
struct Lista: Codable, Identifiable, Hashable {
    var id: String
    var nombre: String
    var tipo: String = "xtream"      // "xtream" o "m3u"
    var servidor: String = ""
    var usuario: String = ""
    var clave: String = ""
    var formato: String = "ts"       // "ts" o "m3u8"
    var url: String = ""
    var epg: String = ""
    /// Cómo se identifica la app ante el servidor (User-Agent). Vacío: el de la app (VLC).
    var agente: String = ""

    var esXtream: Bool { tipo == "xtream" }
    var secciones: [String] { esXtream ? ["tv", "pelis", "series"] : ["tv"] }
}

struct Grupo: Codable, Identifiable, Hashable {
    let id: String
    let nombre: String

    enum CodingKeys: String, CodingKey { case id, nombre = "n" }
}

/// Un canal, película, serie o episodio.
struct Item: Codable, Identifiable, Hashable {
    let id: String
    let nombre: String
    let grupoId: String
    var url: String = ""
    var epg: String = ""
    var ext: String = ""
    var logo: String = ""
    /// Calificación de 0 a 10 (películas y series). 0 = sin nota.
    var nota: Double = 0
    // Solo episodios
    var num: String = ""
    var titulo: String = ""
    var desc: String = ""
    var dur: String = ""

    enum CodingKeys: String, CodingKey {
        case id, nombre = "n", grupoId = "g", url = "u", epg = "e", ext = "x", logo = "l", nota = "r"
        case num, titulo = "t", desc = "d", dur
    }

    init(id: String, nombre: String, grupoId: String, url: String = "", epg: String = "", ext: String = "",
         logo: String = "", nota: Double = 0, num: String = "", titulo: String = "", desc: String = "", dur: String = "") {
        self.id = id; self.nombre = nombre; self.grupoId = grupoId; self.url = url; self.epg = epg; self.ext = ext
        self.logo = logo; self.nota = nota; self.num = num; self.titulo = titulo; self.desc = desc; self.dur = dur
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        nombre = try c.decodeIfPresent(String.self, forKey: .nombre) ?? ""
        grupoId = try c.decodeIfPresent(String.self, forKey: .grupoId) ?? ""
        url = try c.decodeIfPresent(String.self, forKey: .url) ?? ""
        epg = try c.decodeIfPresent(String.self, forKey: .epg) ?? ""
        ext = try c.decodeIfPresent(String.self, forKey: .ext) ?? ""
        logo = try c.decodeIfPresent(String.self, forKey: .logo) ?? ""
        nota = try c.decodeIfPresent(Double.self, forKey: .nota) ?? 0
        num = try c.decodeIfPresent(String.self, forKey: .num) ?? ""
        titulo = try c.decodeIfPresent(String.self, forKey: .titulo) ?? ""
        desc = try c.decodeIfPresent(String.self, forKey: .desc) ?? ""
        dur = try c.decodeIfPresent(String.self, forKey: .dur) ?? ""
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(nombre, forKey: .nombre)
        try c.encode(grupoId, forKey: .grupoId)
        if !url.isEmpty { try c.encode(url, forKey: .url) }
        if !epg.isEmpty { try c.encode(epg, forKey: .epg) }
        if !ext.isEmpty { try c.encode(ext, forKey: .ext) }
        if !logo.isEmpty { try c.encode(logo, forKey: .logo) }
        if nota > 0 { try c.encode(nota, forKey: .nota) }
        if !num.isEmpty { try c.encode(num, forKey: .num) }
        if !titulo.isEmpty { try c.encode(titulo, forKey: .titulo) }
        if !desc.isEmpty { try c.encode(desc, forKey: .desc) }
        if !dur.isEmpty { try c.encode(dur, forKey: .dur) }
    }
}

struct Contenido: Codable {
    var grupos: [Grupo]
    var items: [Item]
    var epg: String? = nil
}

struct Temporada: Identifiable, Hashable {
    let numero: String
    let episodios: [Item]
    var id: String { numero }
}

struct FichaSerie {
    let sinopsis: String
    let portada: String
    let fondo: String
    let datos: String
    let temporadas: [Temporada]
}

struct Programa: Codable, Hashable, Identifiable {
    let inicio: Date
    let fin: Date
    let titulo: String
    let desc: String
    var id: String { "\(inicio.timeIntervalSince1970)-\(titulo)" }

    var progreso: Double {
        let total = max(fin.timeIntervalSince(inicio), 1)
        return min(max(Date().timeIntervalSince(inicio) / total, 0), 1)
    }
}

/// Una entrada de "Seguir viendo".
struct Visto: Codable, Hashable {
    var sec: String            // "pelis" o "series"
    var id: String             // película o serie
    var nombre: String
    var logo: String
    var episodio: String = ""
    var episodioNombre: String = ""
    var pos: Double = 0        // segundos
    var dur: Double = 0
    var fecha: Date = Date()

    var progreso: Double { dur > 0 ? min(max(pos / dur, 0), 1) : 0 }
}

/// Secciones: "tv", "pelis", "series". Para reproducir episodios se usa "episodio".
enum Secciones {
    static func titulo(_ sec: String) -> String {
        switch sec { case "pelis": return "Películas"; case "series": return "Series"; default: return "TV en directo" }
    }
    static func todos(_ sec: String) -> String {
        switch sec { case "pelis": return "Todas las películas"; case "series": return "Todas las series"; default: return "Todos los canales" }
    }
    static func unidades(_ sec: String, _ n: Int) -> String {
        switch sec {
        case "pelis": return "\(n) " + (n == 1 ? "película" : "películas")
        case "series": return "\(n) " + (n == 1 ? "serie" : "series")
        default: return "\(n) " + (n == 1 ? "canal" : "canales")
        }
    }
}

enum Texto {
    /// Para buscar sin importar mayúsculas ni tildes.
    static func normalizar(_ s: String) -> String {
        var r = ""
        r.reserveCapacity(s.count)
        for ch in s.lowercased() {
            switch ch {
            case "á", "à", "â", "ä", "ã", "å": r.append("a")
            case "é", "è", "ê", "ë": r.append("e")
            case "í", "ì", "î", "ï": r.append("i")
            case "ó", "ò", "ô", "ö", "õ": r.append("o")
            case "ú", "ù", "û", "ü": r.append("u")
            case "ñ": r.append("n")
            case "ç": r.append("c")
            default: r.append(ch)
            }
        }
        return r.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// Sustituye con una expresión regular (ICU).
    static func reemplazar(_ s: String, _ patron: String, _ por: String = "", opciones: NSRegularExpression.Options = []) -> String {
        guard let re = try? NSRegularExpression(pattern: patron, options: opciones) else { return s }
        return re.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: por)
    }

    /// Primer grupo de la primera coincidencia.
    static func grupo(_ s: String, _ patron: String, opciones: NSRegularExpression.Options = []) -> String? {
        guard let re = try? NSRegularExpression(pattern: patron, options: opciones),
              let m = re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)),
              m.numberOfRanges > 1, let r = Range(m.range(at: 1), in: s) else { return nil }
        return String(s[r])
    }

    private static let formatoHora: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "es_ES")
        f.dateFormat = "HH:mm"
        return f
    }()

    static func hora(_ d: Date) -> String { formatoHora.string(from: d) }

    static func duracion(_ seg: Double) -> String {
        guard seg.isFinite, seg > 0 else { return "0:00" }
        let s = Int(seg)
        let h = s / 3600, m = (s % 3600) / 60, ss = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, ss) : String(format: "%d:%02d", m, ss)
    }
}
