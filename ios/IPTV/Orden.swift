import Foundation

/// Expresión regular compilada una vez.
struct Patron {
    let re: NSRegularExpression?
    init(_ p: String, _ o: NSRegularExpression.Options = []) { re = try? NSRegularExpression(pattern: p, options: o) }
    func reemplazar(_ s: String, _ por: String = "") -> String {
        guard let re else { return s }
        return re.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: por)
    }
    func primera(_ s: String) -> NSTextCheckingResult? { re?.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) }
    func todas(_ s: String) -> [NSTextCheckingResult] { re?.matches(in: s, range: NSRange(s.startIndex..., in: s)) ?? [] }
}

/// Orden de los canales según los diales de Movistar Plus+ (dial 9 = 7 Región de Murcia).
enum Diales {
    struct Dial { let numero: Int; let nombre: String; let otros: [String]
        init(_ n: Int, _ nombre: String, _ otros: [String] = []) { numero = n; self.nombre = nombre; self.otros = otros }
    }

    static let lista: [Dial] = [
        Dial(1, "La 1", ["la1", "tve 1", "tve1", "tve la 1", "tve"]),
        Dial(2, "La 2", ["la2", "tve 2", "tve2", "tve la 2"]),
        Dial(3, "Antena 3", ["antena3"]),
        Dial(4, "Cuatro", []),
        Dial(5, "Telecinco", ["tele 5", "tele5"]),
        Dial(6, "La Sexta", ["lasexta", "sexta"]),
        Dial(7, "Movistar Plus+", ["movistar", "movistarplus", "m plus", "0", "movistar plus 0", "movistar 0", "m 0"]),
        Dial(8, "Vamos", ["m vamos", "vamos por m", "movistar vamos", "movistar plus vamos"]),
        Dial(9, "7 TV Región Murcia", ["7rm", "7 rm", "la 7", "la7", "7tv", "7", "7 region de murcia", "7tv region de murcia", "7 tv region de murcia", "la 7 region de murcia", "7 murcia"]),
        Dial(12, "Estrenos por M+", []),
        Dial(13, "Hits por M+", []),
        Dial(14, "Originales por M+", []),
        Dial(17, "Documentales por M+", []),
        Dial(20, "Clásicos por M+", []),
        Dial(21, "Acción por M+", []),
        Dial(22, "Comedia por M+", []),
        Dial(23, "Drama por M+", []),
        Dial(24, "Indie por M+", []),
        Dial(25, "Cine Español por M+", []),
        Dial(26, "HBO Max Avances", []),
        Dial(27, "SkyShowtime 1", ["skyshowtime"]),
        Dial(28, "Flixolé 1", ["flixole"]),
        Dial(29, "Flixolé 2", []),
        Dial(30, "TCM", []),
        Dial(31, "AXN Movies", []),
        Dial(32, "BBC Series", []),
        Dial(34, "BBC Top Gear", ["top gear"]),
        Dial(36, "BeMad", ["be mad"]),
        Dial(37, "Star Channel", ["star"]),
        Dial(38, "AXN", []),
        Dial(39, "Warner TV", ["warner"]),
        Dial(40, "Comedy Central", []),
        Dial(41, "Calle 13", []),
        Dial(42, "Cosmo", []),
        Dial(43, "Syfy", ["syfy espana"]),
        Dial(44, "Veo7", ["veo 7"]),
        Dial(45, "Trece", ["13 tv", "trece tv"]),
        Dial(46, "Energy", []),
        Dial(47, "FDF", ["factoria de ficcion"]),
        Dial(48, "Neox", []),
        Dial(49, "Atreseries", []),
        Dial(50, "Vamos por M+ ", ["vamos 1"]),
        Dial(51, "Vamos 2 por M+", []),
        Dial(52, "Primera Federación", []),
        Dial(54, "LaLiga por M+", ["laliga", "la liga"]),
        Dial(55, "DAZN LaLiga", ["dazn la liga"]),
        Dial(56, "LaLiga TV Hypermotion", ["laliga hypermotion", "hypermotion"]),
        Dial(57, "LaLiga 2 por M+", ["la liga 2"]),
        Dial(58, "DAZN La Liga 2", ["dazn laliga 2"]),
        Dial(59, "LaLiga TV Hypermotion 2", ["laliga hypermotion 2", "hypermotion 2"]),
        Dial(60, "Liga de Campeones por M+", ["liga de campeones 1", "champions"]),
        Dial(61, "Liga de Campeones 2 por M+", ["champions 2"]),
        Dial(62, "Liga de Campeones 3 por M+", ["champions 3"]),
        Dial(63, "Deportes por M+", ["deportes 1"]),
        Dial(64, "Deportes 2 por M+", []),
        Dial(65, "Deportes 3 por M+", []),
        Dial(66, "Ellas Vamos por M+", ["ellas vamos"]),
        Dial(67, "Golf por M+", ["golf"]),
        Dial(68, "Golf 2 por M+", ["golf 2"]),
        Dial(69, "DAZN F1", ["f1"]),
        Dial(70, "DAZN 1", []),
        Dial(71, "DAZN 2", []),
        Dial(72, "Eurosport 1", ["eurosport"]),
        Dial(73, "Eurosport 2", []),
        Dial(74, "GOL", ["gol play", "gol mundial"]),
        Dial(75, "Teledeporte", ["tdp"]),
        Dial(76, "Real Madrid TV", []),
        Dial(77, "Caza y Pesca TV", []),
        Dial(78, "Iberalia TV", []),
        Dial(79, "El Garage TV", []),
        Dial(81, "UBEAT", []),
        Dial(82, "National Geographic", ["nat geo"]),
        Dial(83, "Nat Geo Wild", ["national geographic wild"]),
        Dial(84, "BBC History", []),
        Dial(85, "Discovery", ["discovery channel"]),
        Dial(86, "BBC Earth", []),
        Dial(87, "DAZN Baloncesto", []),
        Dial(88, "DAZN Baloncesto 2", []),
        Dial(89, "DMAX", []),
        Dial(90, "DAZN Baloncesto 3", []),
        Dial(92, "BBC Food", []),
        Dial(93, "BBC Lifestyle", []),
        Dial(94, "DKiss", ["d kiss"]),
        Dial(95, "Divinity", []),
        Dial(96, "Nova", []),
        Dial(97, "Mega", []),
        Dial(98, "Ten", []),
        Dial(110, "BabyTV", ["baby tv"]),
        Dial(111, "Disney Junior", ["disney jr"]),
        Dial(113, "Nick Jr", ["nick junior"]),
        Dial(114, "Nickelodeon", []),
        Dial(115, "DreamWorks", ["dreamworks channel"]),
        Dial(117, "Boing", []),
        Dial(118, "Clan TVE", ["clan"]),
        Dial(120, "MTV España", ["mtv"]),
        Dial(123, "Mezzo", []),
        Dial(124, "Mezzo Live HD", ["mezzo live"]),
        Dial(125, "Stingray Classica", []),
        Dial(127, "Canal 24 H.", ["24h", "24 h", "24 horas", "canal 24 horas", "canal 24h", "tve 24h", "tve 24 horas", "24h tve", "la 24h"]),
        Dial(128, "BBC World", ["bbc world news"]),
        Dial(129, "CNN Int.", ["cnn international", "cnn"]),
        Dial(131, "Euronews", []),
        Dial(132, "Al Jazeera English", ["al jazeera"]),
        Dial(133, "France 24 (FR)", ["france 24"]),
        Dial(135, "1 + 1 International", []),
        Dial(136, "CNBC Eur.", ["cnbc europe", "cnbc"]),
        Dial(137, "TV5 Monde", ["tv5"]),
        Dial(138, "Bloomberg", []),
        Dial(139, "El Toro TV", []),
        Dial(140, "Negocios TV", []),
        Dial(141, "CGTN Español", []),
        Dial(142, "CGTN Documentary", []),
        Dial(143, "CGTN English", []),
        Dial(147, "Cubavisión", []),
        Dial(148, "TeleSUR", []),
        Dial(149, "EWTN", []),
        Dial(167, "LaLiga 3 por M+", []),
        Dial(168, "LaLiga 4 por M+", []),
        Dial(169, "LaLiga 5 por M+", []),
        Dial(178, "LaLiga TV Hypermotion 3", ["hypermotion 3"]),
        Dial(180, "M+ Liga de Campeones 4", ["liga de campeones 4"]),
        Dial(181, "M+ Liga de Campeones 5", ["liga de campeones 5"]),
        Dial(182, "M+ Liga de Campeones 6", ["liga de campeones 6"]),
        Dial(183, "M+ Liga de Campeones 7", ["liga de campeones 7"]),
        Dial(184, "M+ Liga de Campeones 8", ["liga de campeones 8"]),
        Dial(185, "M+ Liga de Campeones 9", ["liga de campeones 9"]),
        Dial(186, "M+ Liga de Campeones 10", ["liga de campeones 10"]),
        Dial(191, "M+ Deportes 4", ["deportes 4"]),
        Dial(192, "M+ Deportes 5", ["deportes 5"]),
        Dial(193, "M+ Deportes 6", ["deportes 6"]),
        Dial(194, "M+ Deportes 7", ["deportes 7"]),
        Dial(196, "DAZN 3", []),
        Dial(197, "DAZN 4", []),
    ]

    /// Nombres posibles de cada dial ya normalizados ("|ES| M+ ESTRENOS HD" -> "m estrenos").
    static let alias: [Set<String>] = lista.map { d in
        var nombres = Set<String>()
        for n in [d.nombre] + d.otros {
            let base = Orden.limpiar(n)
            if base.isEmpty { continue }
            nombres.insert(base)
            for sufijo in [" por m", " por movistar"] where base.hasSuffix(sufijo) {
                let x = String(base.dropLast(sufijo.count)).trimmingCharacters(in: .whitespaces)
                nombres.formUnion([x, "m \(x)", "m plus \(x)", "movistar \(x)", "movistar plus \(x)", "\(x) m", "\(x) movistar"])
            }
            if base.hasPrefix("m ") {
                let x = String(base.dropFirst(2)).trimmingCharacters(in: .whitespaces)
                nombres.formUnion([x, "movistar \(x)", "movistar plus \(x)", "\(x) por m"])
            }
        }
        return nombres
    }
}

/// Orden de los canales: los "fijados" van primero; al principio, las cadenas de los diales.
enum Orden {
    private static let etiquetas: Set<String> = [
        "es", "esp", "spain", "espana", "hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "h265", "h264",
        "1080", "1080p", "720", "720p", "50fps", "60fps", "fps", "backup", "bk", "ott", "vip", "live", "tv",
    ]
    private static let noAlfanum = Patron("[^a-z0-9]+")

    private static let cerrojo = NSLock()
    private static var cacheLimpio: [String: String] = [:]

    /// "|ES| ANTENA 3 FHD" -> "antena 3".
    static func limpiar(_ nombre: String) -> String {
        cerrojo.lock()
        if let r = cacheLimpio[nombre] { cerrojo.unlock(); return r }
        cerrojo.unlock()
        let r = palabras(nombre).filter { !etiquetas.contains($0) }.joined(separator: " ")
        cerrojo.lock(); cacheLimpio[nombre] = r; cerrojo.unlock()
        return r
    }

    private static func palabras(_ s: String) -> [String] {
        noAlfanum.reemplazar(Texto.normalizar(s), " ").split(separator: " ").map(String.init)
    }

    /// Estabilidad estimada por el nombre (menos es mejor): HD primero, luego SD, FHD y 4K; reservas y HEVC al final.
    static func rango(_ nombre: String) -> Int {
        let t = Set(palabras(nombre))
        var r: Int
        if t.contains("uhd") || t.contains("4k") || t.contains("8k") { r = 3 }
        else if t.contains("fhd") || t.contains("1080") || t.contains("1080p") { r = 2 }
        else if t.contains("hd") || t.contains("720") || t.contains("720p") { r = 0 }
        else { r = 1 }
        if !t.isDisjoint(with: ["backup", "bk", "multi", "hevc", "h265"]) { r += 5 }
        return r
    }

    /// Todas las versiones de cada canal de los diales, en el orden de los diales; cada grupo, de más a menos estable.
    static func candidatas(_ items: [Item]) -> [[Item]] {
        let limpios = items.map { ($0, limpiar($0.nombre)) }
        var porNombre: [String: [Item]] = [:]
        for (it, n) in limpios { porNombre[n, default: []].append(it) }
        var asignados = Set<String>()
        var res = Array(repeating: [Item](), count: Diales.lista.count)
        for (i, alias) in Diales.alias.enumerated() {
            for a in alias.sorted() { for it in porNombre[a] ?? [] where !asignados.contains(it.id) { asignados.insert(it.id); res[i].append(it) } }
        }
        for (i, alias) in Diales.alias.enumerated() where res[i].isEmpty {
            let largos = alias.filter { $0.count > 4 }
            if largos.isEmpty { continue }
            for (it, n) in limpios where !asignados.contains(it.id) {
                let vale = largos.contains { a in
                    guard n.hasPrefix(a + " ") else { return false }
                    let resto = n.dropFirst(a.count + 1).trimmingCharacters(in: .whitespaces)
                    guard let c = resto.first else { return true }
                    return !c.isNumber
                }
                if vale { asignados.insert(it.id); res[i].append(it) }
            }
        }
        return res.map { $0.sorted { rango($0.nombre) < rango($1.nombre) } }.filter { !$0.isEmpty }
    }

    /// Cuántos de los primeros grupos se prueban por la red al elegir la versión más estable (diales 1 a 9).
    static func cuantosProbar(_ grupos: [[Item]]) -> Int {
        let primeros = Set(Diales.alias.prefix(9).flatMap { $0 })
        var n = 0
        for g in grupos { if g.contains(where: { primeros.contains(limpiar($0.nombre)) }) { n += 1 } else { break } }
        return n
    }

    static func principales(_ items: [Item]) -> [String] { candidatas(items).compactMap { $0.first?.id } }
    static func duplicadas(_ items: [Item]) -> [String] { candidatas(items).flatMap { $0.dropFirst().map { $0.id } } }
}

/// Nombres limpios y logos propios para los canales (colección pública tv-logo/tv-logos).
enum Logos {
    private static let base = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/spain/"

    private static let disponibles: Set<String> = ["24h", "3-24", "7-television-region-de-murcia", "8tv", "a-punt", "accion-por-movistar-plus", "all-flamenco-4k", "amc-break", "amc-crime", "amc", "amc-selekt", "andalucia-tv", "antena-3", "antena-3-hd", "aragon-tv", "atreseries", "axn", "axn-hd", "axn-movies", "axn-movies-hd", "axn-white", "axn-white-hd", "baby-tv", "barca-tv", "be-mad-tv", "be-mad-tv-hd", "beteve", "betis-tv", "blaze", "boing", "bom-cine", "calle-13", "canal-11-la-palma", "canal-4-tenerife", "canal-cocina", "canal-extremadura", "canal-futbol-replay", "canal-galeria", "canal-hollywood", "canal-panda", "canal-sur-1", "canal-sur-2", "canal-sur-andalucia", "castilla-de-mancha", "caza-y-pesca", "cazavision", "cero", "cgtn-espanol", "cine-espanol-por-movistar-plus", "cine-por-movistar-plus", "clan", "clasicos-por-movistar-plus", "comedia-por-movistar-plus", "comedy-central", "comedy-central-hd", "cosmo", "cuatro", "cuatro-hd", "dark", "dazn-1", "dazn-2", "dazn-3", "dazn-4", "dazn", "dazn-f1-4k", "dazn-f1", "dazn-laliga-2", "dazn-laliga-3", "dazn-laliga-4", "dazn-laliga-5", "dazn-laliga", "decasa", "deportes-2-por-movistar-plus", "deportes-3-por-movistar-plus", "deportes-4-por-movistar-plus", "deportes-5-por-movistar-plus", "deportes-6-por-movistar-plus", "deportes-7-por-movistar-plus", "deportes-8-por-movistar-plus", "deportes-por-movistar-plus", "discovery-channel", "discovery-channel-hd", "disney-channel", "disney-jr", "divinity", "dkiss", "dmax", "documentales-por-movistar-plus", "drama-por-movistar-plus", "dreamworks-channel", "el-33", "el-toro-tv", "ellas-vamos-por-movistar-plus", "energy", "escapa-tv", "esport-3", "etb-basque", "etb1", "etb2", "etb3", "etb4", "eurosport-1", "eurosport-1-hd", "eurosport-2", "eurosport-2-hd", "extreme-sports-channel", "fashion-tv", "fast-and-fun-box", "fast-and-fun-box-hd", "fdf", "fibracat-tv", "fibwi4", "fight-box", "fight-box-hd", "fight-sports", "fox", "fox-life", "galicia-2", "galicia", "game-toon", "game-toon-hd", "garage-tv", "gol", "gol-play", "golf-2-por-movistar-plus", "golf-por-movistar-plus", "historia", "historia-hd", "horse-tv", "ib3", "iberalia-tv", "indie-por-movistar-plus", "inti", "la-ocho", "la7", "la8", "laliga-hdr-2-por-movistar-plus", "laliga-hdr-por-movistar-plus", "laliga-tv-2-por-movistar-plus", "laliga-tv-3-por-movistar-plus", "laliga-tv-4-por-movistar-plus", "laliga-tv-5-por-movistar-plus", "laliga-tv-6-por-movistar-plus", "laliga-tv-7-por-movistar-plus", "laliga-tv-hypermotion-2", "laliga-tv-hypermotion-3", "laliga-tv-hypermotion-4", "laliga-tv-hypermotion-5", "laliga-tv-hypermotion", "laliga-tv-por-movistar-plus", "laliga-tv-uhd-por-movistar-plus", "laotra", "lasexta", "liga-de-campeones-10-por-movistar-plus", "liga-de-campeones-11-por-movistar-plus", "liga-de-campeones-12-por-movistar-plus", "liga-de-campeones-13-por-movistar-plus", "liga-de-campeones-14-por-movistar-plus", "liga-de-campeones-15-por-movistar-plus", "liga-de-campeones-16-por-movistar-plus", "liga-de-campeones-17-por-movistar-plus", "liga-de-campeones-2-hdr-por-movistar-plus", "liga-de-campeones-2-uhd-por-movistar-plus", "liga-de-campeones-3-por-movistar-plus", "liga-de-campeones-4-por-movistar-plus", "liga-de-campeones-5-por-movistar-plus", "liga-de-campeones-6-por-movistar-plus", "liga-de-campeones-7-por-movistar-plus", "liga-de-campeones-8-por-movistar-plus", "liga-de-campeones-9-por-movistar-plus", "liga-de-campeones-hdr-por-movistar-plus", "liga-de-campeones-por-movistar-plus", "liga-de-campeones-uhd-por-movistar-plus", "localia", "lolly-kids", "love-nature", "lux-mallorca-tv", "mega", "mezzo", "mezzo-live", "mirame-tv", "moto-adv", "movistar-plus", "mtv-00s", "mtv", "mtv-live", "musica-por-movistar-plus", "my-zen-tv", "national-geographic", "national-geographic-hd", "national-geographic-wild", "national-geographic-wild-hd", "nautical-channel", "navarra-television-2", "navarra-television", "negocios", "neox", "neox-hd", "nick-jr", "nickelodeon", "nova", "odisea-4k", "odisea", "odisea-hd", "originales-por-movistar-plus", "out-tv", "paramount-network", "paramount-network-hz", "playboy-tv", "popular-tv-cantabria", "popular-tv-la-rioja", "popular-tv-melilla", "qwest-tv-mix", "real-madrid-tv", "rtvce", "run-time", "selekt", "series-por-movistar-plus", "sol-musica", "somos", "speed-factor", "squirrel-dos", "star", "stingray-classica", "stingray-djazz", "stingray-festival-4k", "stingray-iconcerts", "sundance-tv", "super3-el-33", "super3", "suspense-por-movistar-plus", "syfy", "syfy-hz", "tcm", "tdp", "tef-televisio-deivissa-i-formentera", "tele-madrid", "telecinco", "television-canaria", "television-melilla", "television-murciana", "ten", "tnt", "toros", "tpa", "tpa7", "tpa8", "tpa9", "trace-sport-stars", "trece", "tv3-cat", "tve-1", "tve-2-cat", "tve-2", "tvr", "u-beat", "vamos-por-movistar-plus", "veo7", "viajar", "viajar-hd", "warner-tv", "xtrm"]

    private static let propios: [String: String] = [
        "la 1": "tve-1", "la 2": "tve-2", "tve 1": "tve-1", "tve 2": "tve-2", "la sexta": "lasexta",
        "7 tv region murcia": "7-television-region-de-murcia", "7rm": "7-television-region-de-murcia",
        "movistar plus": "movistar-plus", "vamos": "vamos-por-movistar-plus", "telemadrid": "tele-madrid",
        "24h": "24h", "canal 24 horas": "24h", "teledeporte": "tdp", "be mad": "be-mad-tv", "bemad": "be-mad-tv",
        "trece": "trece", "13tv": "trece", "disney junior": "disney-jr", "castilla la mancha": "castilla-de-mancha",
        "cmm": "castilla-de-mancha", "tv3": "tv3-cat", "a punt": "a-punt", "canal sur": "canal-sur-1",
    ]

    private static let cerrojo = NSLock()
    private static var cacheNombre: [String: String] = [:]
    private static var cacheLogo: [String: String] = [:]
    private static var cacheVod: [String: (String, String?)] = [:]

    private static let prefijo = Patron(#"^\s*(?:[\[(|]?\s*[A-Za-z]{2,6}\s*[\])|]\s*|[A-Za-z]{2,6}\s*[:|]\s*|[A-Z]{2,3}\s+-\s+)+"#)
    private static let etiqueta = Patron(#"(?:[\s\-|]+|^)(?:FHD|UHD|HD|SD|4K|8K|HEVC|H\.?26[45]|1080[pi]?|720p?|50\s?FPS|60\s?FPS|BACKUP|BK|VIP|LQ|HQ|\(?(?:BACKUP|ALT)\)?)(?=$|[\s\-|)\]])"#, .caseInsensitive)
    private static let superindices = Patron("[ᴬ-ᵛᶠᴴᴰᵁᴷˢ⁰-⁹]+")
    private static let espacios = Patron("\\s+")

    /// El nombre del dial de Movistar (si lo es) o el nombre sin prefijos ni calidades.
    static func nombre(_ original: String) -> String {
        cerrojo.lock()
        if let r = cacheNombre[original] { cerrojo.unlock(); return r }
        cerrojo.unlock()
        let b = Orden.limpiar(original)
        let r: String
        if let i = Diales.alias.firstIndex(where: { $0.contains(b) }) { r = Diales.lista[i].nombre } else { r = limpiarVisible(original) }
        cerrojo.lock(); cacheNombre[original] = r; cerrojo.unlock()
        return r
    }

    private static func limpiarVisible(_ n: String) -> String {
        var s = superindices.reemplazar(n, " ")
        s = prefijo.reemplazar(s)
        for _ in 0..<3 { s = etiqueta.reemplazar(s) }
        s = espacios.reemplazar(s, " ").trimmingCharacters(in: CharacterSet(charactersIn: " -|:"))
        if s.isEmpty { return n.trimmingCharacters(in: .whitespaces) }
        // TODO EN MAYÚSCULAS -> como título, salvo siglas cortas ("AMC CRIME" -> "AMC Crime")
        if s == s.uppercased() && s.contains(where: { $0.isLetter }) {
            s = s.split(separator: " ").map { w in w.count > 4 ? w.lowercased().capitalized : String(w) }.joined(separator: " ")
        }
        return s
    }

    private static let prefijoVod = Patron(#"^\s*(?:[\[(|]?\s*[A-Z]{2,3}\s*[\])|]\s*|[A-Z]{2,3}\s*[:|]\s*|[A-Z]{2,3}\s+-\s+)+"#)
    private static let anio = Patron(#"\s*[(\[]((?:19|20)\d{2})[)\]]\s*$"#)
    private static let etiquetaVod = "4K|8K|UHD|FHD|HD|SD|HDR10\\+?|HDR|DV|DOLBY VISION|1080P|720P|2160P|HEVC|H\\.?26[45]|X26[45]|MULTI(?:[ -]?SUB)?|MULTIAUDIO|DUAL(?:[ -]?AUDIO)?|VOSE|VOS|VO|SUB(?:S|TITULADA|TITULADO)?|LAT(?:INO)?|CAST(?:ELLANO)?|ESP(?:A[NÑ]OL)?|SPANISH|ESTRENO|NUEVO|NEW|CAM|TS|SCREENER"
    private static let etiquetaVodCaja = Patron("\\s*[\\[(](?:\\s*(?:\(etiquetaVod))\\s*[,/|+ -]*)+[\\])]", .caseInsensitive)
    private static let etiquetaVodFinal = Patron("(?:\\s+[-|]?\\s*(?:\(etiquetaVod)))+\\s*$")

    /// "ES - Un plan perfecto [4K] (2026)" -> ("Un plan perfecto", "2026").
    static func tituloVod(_ n: String) -> (String, String?) {
        cerrojo.lock()
        if let r = cacheVod[n] { cerrojo.unlock(); return r }
        cerrojo.unlock()
        var s = prefijoVod.reemplazar(superindices.reemplazar(n, " ")).trimmingCharacters(in: .whitespaces)
        s = etiquetaVodCaja.reemplazar(s).trimmingCharacters(in: .whitespaces)
        var a: String? = nil
        for _ in 0..<2 {
            if let m = anio.primera(s), let r = Range(m.range, in: s), let g = Range(m.range(at: 1), in: s) {
                if a == nil { a = String(s[g]) }
                s = String(s[..<r.lowerBound]).trimmingCharacters(in: .whitespaces)
            }
            s = etiquetaVodFinal.reemplazar(s).trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: "-|: "))
        }
        let r = (s.isEmpty ? n.trimmingCharacters(in: .whitespaces) : s, a)
        cerrojo.lock(); cacheVod[n] = r; cerrojo.unlock()
        return r
    }

    static func titulo(_ n: String) -> String { tituloVod(n).0 }

    /// Logo de la colección tv-logos si el canal está; si no, el de la lista.
    static func de(_ item: Item) -> String {
        let clave = item.nombre + "\u{0}" + item.logo
        cerrojo.lock()
        if let r = cacheLogo[clave] { cerrojo.unlock(); return r }
        cerrojo.unlock()
        let b = Patron("[^a-z0-9]+").reemplazar(Texto.normalizar(nombre(item.nombre)).replacingOccurrences(of: "+", with: " plus"), " ")
            .trimmingCharacters(in: .whitespaces)
        let candidatos = [propios[b],
                          b.replacingOccurrences(of: " por m plus", with: " por movistar plus").replacingOccurrences(of: " ", with: "-"),
                          b.replacingOccurrences(of: " ", with: "-"),
                          b.replacingOccurrences(of: " ", with: "")].compactMap { $0 }
        let r = candidatos.first { disponibles.contains($0) }.map { base + $0 + "-es.png" } ?? item.logo
        cerrojo.lock(); cacheLogo[clave] = r; cerrojo.unlock()
        return r
    }
}

/// Detecta, por el nombre de los grupos y de cada elemento, lo que no está en castellano.
enum Idioma {
    private static let castellano: Set<String> = ["es", "esp", "spa", "spain", "espana", "castellano", "cast", "spanish"]
    private static let otros: Set<String> = [
        "en", "eng", "uk", "us", "usa", "gb", "english", "fr", "fra", "fre", "france", "french", "de", "ger", "deu", "german",
        "deutsch", "deutschland", "it", "ita", "italia", "italy", "italian", "pt", "por", "portugal", "br", "brasil", "brazil",
        "ar", "ara", "arab", "arabic", "tr", "tur", "turk", "turkey", "turkiye", "nl", "ned", "dutch", "holland", "pl", "pol",
        "polska", "poland", "ru", "rus", "russia", "ro", "rom", "romania", "al", "alb", "albania", "gr", "greece", "greek",
        "in", "ind", "india", "hindi", "pk", "pak", "pakistan", "cat", "catala", "mx", "mex", "mexico", "lat", "latino",
        "latam", "latin", "exyu", "ex-yu", "yu", "se", "swe", "sweden", "no", "nor", "norway", "dk", "den", "denmark", "fi",
        "fin", "finland", "be", "bel", "belgium", "ch", "swiss", "at", "austria", "au", "aus", "australia", "ir", "iran",
        "persian", "kr", "korea", "kurd", "kurdish", "cn", "china", "chinese", "jp", "japan", "japanese", "ph", "filipino",
        "afr", "africa", "ca", "canada", "il", "israel", "hu", "hun", "hungary", "cz", "czech", "sk", "bg", "bulgaria",
        "hr", "croatia", "rs", "serbia", "ua", "ukraine", "vose", "vos", "vo", "sub", "subs", "subtitulado", "multisub",
    ]
    private static let grupoOtros: Set<String> = otros.filter { $0.count >= 4 || $0 == "uk" || $0 == "usa" }
    private static let grupoCastellano: Set<String> = ["spain", "espana", "castellano", "spanish", "espanol", "es"]
    private static let prefijo = Patron("^[\\[(|\\s]*([a-z\\-]{2,12})\\s*[\\])|:\\-]+")
    private static let corchetes = Patron("[\\[(]([a-z\\-]{2,12})[\\])]")
    private static let noAlfa = Patron("[^a-z0-9 ]+")

    /// "es", "otro" o nil si no se sabe.
    static func de(_ texto: String, esGrupo: Bool) -> String? {
        let n = Texto.normalizar(texto)
        var marcas: [String] = []
        if let m = prefijo.primera(n), let r = Range(m.range(at: 1), in: n) { marcas.append(String(n[r])) }
        for m in corchetes.todas(n) { if let r = Range(m.range(at: 1), in: n) { marcas.append(String(n[r])) } }
        for m in marcas {
            let k = m.replacingOccurrences(of: "-", with: "")
            if castellano.contains(k) { return "es" }
            if otros.contains(k) || otros.contains(m) { return "otro" }
        }
        if esGrupo {
            let primera = noAlfa.reemplazar(n, " ").trimmingCharacters(in: .whitespaces).split(separator: " ").first.map(String.init) ?? ""
            if grupoCastellano.contains(primera) { return "es" }
            if grupoOtros.contains(primera) { return "otro" }
        }
        return nil
    }
}
