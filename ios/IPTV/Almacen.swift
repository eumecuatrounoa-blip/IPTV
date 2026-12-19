import Foundation

/// Listas guardadas, lo oculto, el orden de los canales y el historial, en el dispositivo.
enum Almacen {
    private static let d = UserDefaults.standard
    private static let cerrojo = NSLock()
    private static var cacheOcultos: [String: Set<String>] = [:]
    private static var cacheFijos: [String: [String]] = [:]

    /// Sube cada vez que cambia lo oculto, el orden o se descarga algo.
    static var version = 0

    // MARK: Listas

    static func listas() -> [Lista] {
        guard let data = d.data(forKey: "listas"), let l = try? JSONDecoder().decode([Lista].self, from: data) else { return [] }
        return l
    }

    static func lista(_ id: String?) -> Lista? { listas().first { $0.id == id } }

    private static func guardarListas(_ l: [Lista]) {
        if let data = try? JSONEncoder().encode(l) { d.set(data, forKey: "listas") }
    }

    static func guardarLista(_ l: Lista) {
        var ls = listas()
        if let i = ls.firstIndex(where: { $0.id == l.id }) { ls[i] = l } else { ls.append(l) }
        guardarListas(ls)
    }

    static func borrarLista(_ id: String) {
        guardarListas(listas().filter { $0.id != id })
        for k in d.dictionaryRepresentation().keys where k.hasPrefix("og_\(id)_") || k.hasPrefix("oc_\(id)_") || k == "fx_\(id)" || k.hasSuffix("_\(id)") {
            d.removeObject(forKey: k)
        }
        cerrojo.lock()
        cacheOcultos = cacheOcultos.filter { !$0.key.contains("_\(id)_") }
        cacheFijos[id] = nil
        cerrojo.unlock()
        Cache.borrar(id)
        version += 1
    }

    static var ultimaLista: String? {
        get { d.string(forKey: "ultima_lista") }
        set { d.set(newValue, forKey: "ultima_lista") }
    }

    // MARK: Orden y ocultos

    /// Canales fijados arriba, en su orden. nil si aún no se han preparado para esta lista.
    static func fijos(_ id: String) -> [String]? {
        cerrojo.lock(); defer { cerrojo.unlock() }
        if let f = cacheFijos[id] { return f }
        guard let f = d.stringArray(forKey: "fx_\(id)") else { return nil }
        cacheFijos[id] = f
        return f
    }

    static func guardarFijos(_ id: String, _ l: [String]) {
        cerrojo.lock()
        cacheFijos[id] = l
        cerrojo.unlock()
        d.set(l, forKey: "fx_\(id)")
        version += 1
    }

    /// que: "g" grupos, "c" elementos.
    static func ocultos(_ id: String, _ sec: String, _ que: String) -> Set<String> {
        let clave = "o\(que)_\(id)_\(sec)"
        cerrojo.lock(); defer { cerrojo.unlock() }
        if let s = cacheOcultos[clave] { return s }
        let s = Set(d.stringArray(forKey: clave) ?? [])
        cacheOcultos[clave] = s
        return s
    }

    static func guardarOcultos(_ id: String, _ sec: String, _ que: String, _ s: Set<String>) {
        let clave = "o\(que)_\(id)_\(sec)"
        cerrojo.lock()
        cacheOcultos[clave] = s
        cerrojo.unlock()
        d.set(Array(s), forKey: clave)
        version += 1
    }

    // MARK: Actualización

    static func horasAuto(_ id: String) -> Int { d.object(forKey: "auto_horas_\(id)") as? Int ?? 24 }
    static func ponerHorasAuto(_ id: String, _ h: Int) { d.set(h, forKey: "auto_horas_\(id)") }
    static func actualizada(_ id: String) -> Date? { d.object(forKey: "actualizada_\(id)") as? Date }
    static func marcarActualizada(_ id: String) { d.set(Date(), forKey: "actualizada_\(id)") }
    static func caducidad(_ id: String) -> Double? { d.object(forKey: "venc_\(id)") as? Double }
    static func ponerCaducidad(_ id: String, _ v: Double) { d.set(v, forKey: "venc_\(id)") }

    // MARK: Último canal

    static func guardarUltimo(_ lista: String, _ sec: String, _ item: String) {
        d.set([lista, sec, item], forKey: "ultimo")
    }

    static func ultimo() -> (lista: String, sec: String, item: String)? {
        guard let a = d.stringArray(forKey: "ultimo"), a.count == 3 else { return nil }
        return (a[0], a[1], a[2])
    }
}

/// Historial de películas y series para seguir donde se dejó.
enum Historial {
    private static let d = UserDefaults.standard
    private static let maximo = 40
    static var version = 0

    static func todos(_ lista: String) -> [Visto] {
        guard let data = d.data(forKey: "h_\(lista)"), let l = try? JSONDecoder().decode([Visto].self, from: data) else { return [] }
        return l.sorted { $0.fecha > $1.fecha }
    }

    static func de(_ lista: String, _ sec: String, _ id: String) -> Visto? {
        todos(lista).first { $0.sec == sec && $0.id == id }
    }

    private static func escribir(_ lista: String, _ l: [Visto]) {
        let r = Array(l.sorted { $0.fecha > $1.fecha }.prefix(maximo))
        if let data = try? JSONEncoder().encode(r) { d.set(data, forKey: "h_\(lista)") }
        version += 1
    }

    static func guardar(_ lista: String, _ v: Visto) {
        escribir(lista, todos(lista).filter { !($0.sec == v.sec && $0.id == v.id) } + [v])
    }

    static func quitar(_ lista: String, _ sec: String, _ id: String) {
        escribir(lista, todos(lista).filter { !($0.sec == sec && $0.id == id) })
    }

    /// Punto de cada episodio: id -> [posición, duración] en segundos.
    static func episodios(_ lista: String, _ serie: String) -> [String: [Double]] {
        guard let data = d.data(forKey: "e_\(lista)_\(serie)"),
              let m = try? JSONDecoder().decode([String: [Double]].self, from: data) else { return [:] }
        return m
    }

    static func guardarEpisodio(_ lista: String, _ serie: String, _ ep: String, _ pos: Double, _ dur: Double) {
        var m = episodios(lista, serie)
        m[ep] = [pos, dur]
        if let data = try? JSONEncoder().encode(m) { d.set(data, forKey: "e_\(lista)_\(serie)") }
    }

    /// Se reanuda si se vio más de 30 segundos y menos del 95 %.
    static func reanudable(_ pos: Double, _ dur: Double) -> Bool { pos > 30 && (dur <= 0 || pos < dur * 0.95) }
    static func terminado(_ pos: Double, _ dur: Double) -> Bool { dur > 0 && pos >= dur * 0.95 }
}

/// Copia en archivo de lo descargado de cada lista (una por sección).
enum Cache {
    static var carpeta: URL {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("IPTV", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }

    static func archivo(_ id: String, _ sec: String) -> URL { carpeta.appendingPathComponent("cache_\(id)_\(sec).json") }

    static func leer(_ id: String, _ sec: String) -> Contenido? {
        guard let data = try? Data(contentsOf: archivo(id, sec)) else { return nil }
        return try? JSONDecoder().decode(Contenido.self, from: data)
    }

    static func escribir(_ id: String, _ sec: String, _ c: Contenido) {
        if let data = try? JSONEncoder().encode(c) { try? data.write(to: archivo(id, sec), options: .atomic) }
    }

    static func borrar(_ id: String) {
        let fm = FileManager.default
        if let fs = try? fm.contentsOfDirectory(atPath: carpeta.path) {
            for f in fs where f.contains("_\(id)") { try? fm.removeItem(at: carpeta.appendingPathComponent(f)) }
        }
    }
}
