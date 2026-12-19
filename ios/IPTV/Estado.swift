import SwiftUI

/// Lo que se va a reproducir a pantalla completa.
struct Reproduccion: Identifiable {
    let id = UUID()
    let lista: Lista
    let sec: String              // "tv", "pelis" o "episodio"
    let items: [Item]
    let indice: Int
    var serieId = ""
    var serieNombre = ""
    var seriePortada = ""
}

/// Estado de la app: listas, lista abierta y su contenido por sección.
@MainActor
final class Estado: ObservableObject {
    @Published var listas: [Lista] = Almacen.listas()
    @Published var lista: Lista?
    @Published var version = 0
    @Published var cargando: String?
    @Published var aviso: (titulo: String, texto: String)?
    @Published var reproduccion: Reproduccion?
    @Published var gestionarListas = false

    private var datos: [String: Contenido] = [:]
    private var memoria: [String: (Int, [Item])] = [:]
    private var normalizados: [String: [String: String]] = [:]
    private var automaticoEnMarcha = false

    init() {
        if let id = Almacen.ultimaLista, let l = Almacen.lista(id) { abrirDesdeCache(l) }
    }

    // MARK: Datos

    func grupos(_ sec: String) -> [Grupo] { datos[sec]?.grupos ?? [] }
    func items(_ sec: String) -> [Item] { datos[sec]?.items ?? [] }
    func tiene(_ sec: String) -> Bool { datos[sec] != nil }
    var epgDeLaLista: String? { datos["tv"]?.epg }

    func nombresNormalizados(_ sec: String) -> [String: String] {
        if let n = normalizados[sec] { return n }
        var m: [String: String] = [:]
        for it in items(sec) { m[it.id] = Texto.normalizar(it.nombre) }
        normalizados[sec] = m
        return m
    }

    /// Repinta las pantallas tras ocultar, ordenar o descargar.
    func refrescar() {
        Almacen.version += 1
        version = Almacen.version
    }

    private func abrirDesdeCache(_ l: Lista) {
        datos = [:]; memoria = [:]; normalizados = [:]
        for sec in l.secciones { if let c = Cache.leer(l.id, sec) { datos[sec] = c } }
        lista = l
        Almacen.ultimaLista = l.id
        refrescar()
    }

    /// Abre una lista: lo guardado en el dispositivo y, si falta algo, lo descarga.
    func abrir(_ l: Lista) async {
        abrirDesdeCache(l)
        if l.secciones.contains(where: { datos[$0] == nil }) {
            await actualizar(l, optimizar: true)
        }
    }

    func guardarLista(_ l: Lista) {
        Almacen.guardarLista(l)
        listas = Almacen.listas()
    }

    func borrarLista(_ l: Lista) {
        Almacen.borrarLista(l.id)
        Task { await Guia.shared.olvidar(l.id) }
        listas = Almacen.listas()
        if lista?.id == l.id { lista = nil; datos = [:]; Almacen.ultimaLista = nil }
        refrescar()
    }

    /// Descarga de nuevo todas las secciones. Devuelve el error, si lo hay.
    @discardableResult
    func descargarTodo(_ l: Lista, avisar: Bool = true) async -> String? {
        do {
            for sec in l.secciones {
                if avisar { cargando = "Descargando \(Secciones.titulo(sec).lowercased())…" }
                let c = try await Fuente.descargar(l, sec)
                await Task.detached(priority: .utility) { Cache.escribir(l.id, sec, c) }.value
                if lista?.id == l.id { datos[sec] = c; normalizados[sec] = nil }
            }
            Almacen.marcarActualizada(l.id)
            await Guia.shared.olvidar(l.id)
            _ = await Fuente.caducidad(l)
            refrescar()
            return nil
        } catch {
            return error.localizedDescription
        }
    }

    /// Actualizar lista: descargar y, después, ordenar y optimizar los canales.
    func actualizar(_ l: Lista, optimizar: Bool) async {
        cargando = "Actualizando la lista…"
        if let e = await descargarTodo(l) {
            cargando = nil
            aviso = ("No se pudo descargar la lista", e)
            return
        }
        if optimizar, !Orden.candidatas(items("tv")).isEmpty { await elegirEstables(l, mostrarResumen: false) }
        cargando = nil
    }

    /// Actualización automática según el intervalo elegido (12 h, 24 h o semanal).
    func automatico() async {
        guard let l = lista, !automaticoEnMarcha, reproduccion == nil else { return }
        let ultima = Almacen.actualizada(l.id) ?? .distantPast
        guard Date().timeIntervalSince(ultima) >= Double(Almacen.horasAuto(l.id)) * 3600 else { return }
        automaticoEnMarcha = true
        await descargarTodo(l, avisar: false)
        automaticoEnMarcha = false
    }

    // MARK: Visibles

    func gruposVisibles(_ sec: String) -> [Grupo] {
        guard let l = lista else { return [] }
        let og = Almacen.ocultos(l.id, sec, "g")
        return grupos(sec).filter { !og.contains($0.id) }
    }

    /// Elementos visibles (ni ellos ni su grupo están ocultos). grupo nil: todos.
    func visibles(_ sec: String, _ grupo: String? = nil) -> [Item] {
        guard let l = lista else { return [] }
        let clave = "\(sec)|\(grupo ?? "*")"
        if let m = memoria[clave], m.0 == Almacen.version { return m.1 }
        let r = calcular(l, sec, grupo)
        memoria[clave] = (Almacen.version, r)
        return r
    }

    private func calcular(_ l: Lista, _ sec: String, _ grupo: String?) -> [Item] {
        let og = Almacen.ocultos(l.id, sec, "g")
        var oc = Almacen.ocultos(l.id, sec, "c")
        let todos = items(sec)
        if sec != "tv" {
            return todos.filter { !oc.contains($0.id) && !og.contains($0.grupoId) && (grupo == nil || $0.grupoId == grupo) }
                .sorted { $0.nota > $1.nota }
        }
        var fijos = Almacen.fijos(l.id)
        if fijos == nil {
            // Primera vez: una versión de cada canal de los diales (la más estable por su nombre); las demás, ocultas.
            let p = Orden.principales(todos)
            Almacen.guardarFijos(l.id, p)
            let dup = Orden.duplicadas(todos)
            if !dup.isEmpty { oc.formUnion(dup); Almacen.guardarOcultos(l.id, sec, "c", oc) }
            fijos = p
        }
        let lista = todos.filter { !oc.contains($0.id) && !og.contains($0.grupoId) && (grupo == nil || $0.grupoId == grupo) }
        guard let f = fijos, !f.isEmpty else { return lista }
        var puesto: [String: Int] = [:]
        for (i, id) in f.enumerated() where puesto[id] == nil { puesto[id] = i }
        // Orden estable: los fijados por su puesto; el resto, en el orden de la lista.
        return lista.enumerated().sorted { a, b in
            let pa = puesto[a.element.id] ?? Int.max, pb = puesto[b.element.id] ?? Int.max
            return pa != pb ? pa < pb : a.offset < b.offset
        }.map { $0.element }
    }

    // MARK: Canales: fijar, ocultar

    func esFijo(_ item: Item) -> Int? {
        guard let l = lista else { return nil }
        return Almacen.fijos(l.id)?.firstIndex(of: item.id)
    }

    func fijar(_ item: Item) {
        guard let l = lista else { return }
        var f = Almacen.fijos(l.id) ?? []
        f.removeAll { $0 == item.id }
        f.append(item.id)
        Almacen.guardarFijos(l.id, f); refrescar()
    }

    func moverFijo(_ item: Item, _ paso: Int) {
        guard let l = lista, var f = Almacen.fijos(l.id), let i = f.firstIndex(of: item.id) else { return }
        let j = i + paso
        guard j >= 0, j < f.count else { return }
        f.swapAt(i, j)
        Almacen.guardarFijos(l.id, f); refrescar()
    }

    func quitarFijo(_ item: Item) {
        guard let l = lista, var f = Almacen.fijos(l.id) else { return }
        f.removeAll { $0 == item.id }
        Almacen.guardarFijos(l.id, f); refrescar()
    }

    func ocultar(_ sec: String, _ items: [String], grupos: Bool = false, ocultar: Bool = true) {
        guard let l = lista else { return }
        let que = grupos ? "g" : "c"
        var s = Almacen.ocultos(l.id, sec, que)
        if ocultar { s.formUnion(items) } else { s.subtract(items) }
        Almacen.guardarOcultos(l.id, sec, que, s); refrescar()
    }

    // MARK: Comprobar canales

    /// Prueba todas las versiones de cada canal de los diales y se queda con la que responde (HD estable y rápida).
    func elegirEstables(_ l: Lista, mostrarResumen: Bool = true) async {
        let grupos = Orden.candidatas(items("tv"))
        if grupos.isEmpty {
            aviso = ("Canales", "No he encontrado en esta lista ningún canal de los diales de Movistar Plus+ por su nombre. Puedes fijar cualquier canal manteniéndolo pulsado.")
            return
        }
        let aProbar = Orden.cuantosProbar(grupos)
        let pruebas = grupos.prefix(aProbar).reduce(0) { $0 + ($1.count > 1 ? $1.count : 0) }
        cargando = "Buscando la versión más estable de cada canal…"
        var elegidos: [Item] = []
        for (gi, cands) in grupos.enumerated() {
            if cands.count == 1 || gi >= aProbar { elegidos.append(cands[0]); continue }
            cargando = "Probando \(Logos.nombre(cands[0].nombre)) (\(gi + 1) de \(aProbar))…"
            var buenas: [(Item, Double)] = []
            for c in cands {
                let t0 = Date()
                if await Comprobador.funciona(l, c) { buenas.append((c, Date().timeIntervalSince(t0))) }
                if l.esXtream { try? await Task.sleep(nanoseconds: 1_200_000_000) }
            }
            let mejor = buenas.min { a, b in
                let ra = Orden.rango(a.0.nombre), rb = Orden.rango(b.0.nombre)
                return ra != rb ? ra < rb : a.1 < b.1
            }
            elegidos.append(mejor?.0 ?? cands[0])
        }
        let todas = Set(grupos.flatMap { $0 }.map { $0.id })
        let ids = Set(elegidos.map { $0.id })
        let otros = (Almacen.fijos(l.id) ?? []).filter { !todas.contains($0) }
        Almacen.guardarFijos(l.id, elegidos.map { $0.id } + otros)
        var oc = Almacen.ocultos(l.id, "tv", "c")
        oc.formUnion(todas.subtracting(ids))
        oc.subtract(ids)
        Almacen.guardarOcultos(l.id, "tv", "c", oc)
        refrescar()
        cargando = nil
        if mostrarResumen {
            aviso = ("Canales ordenados", "Orden de los diales de Movistar Plus+, una versión de cada canal (\(pruebas) versiones probadas en los primeros diales). Los primeros:\n\n" +
                     elegidos.prefix(12).map { "• " + $0.nombre }.joined(separator: "\n") +
                     "\n\nLas otras versiones quedan ocultas (puedes mostrarlas en Ajustes → Canales y grupos visibles).")
        }
    }

    @Published var comprobando: (hechos: Int, total: Int, fallan: Int)?
    @Published var noResponden: [Item]?
    private var cancelarComprobacion = false

    /// Comprueba los canales visibles y ofrece ocultar los que no responden. Con Xtream, de uno en uno.
    func comprobarTodos() async {
        guard let l = lista else { return }
        let canales = visibles("tv")
        guard !canales.isEmpty else { return }
        cancelarComprobacion = false
        var fallan: [Item] = []
        comprobando = (0, canales.count, 0)
        for (i, c) in canales.enumerated() {
            if cancelarComprobacion { break }
            if !(await Comprobador.funciona(l, c)) { fallan.append(c) }
            comprobando = (i + 1, canales.count, fallan.count)
            if l.esXtream { try? await Task.sleep(nanoseconds: 2_000_000_000) }
        }
        let cancelado = cancelarComprobacion
        comprobando = nil
        if cancelado { return }
        if fallan.isEmpty { aviso = ("Todo correcto", "Los \(canales.count) canales responden.") } else { noResponden = fallan }
    }

    func cancelarComprobar() { cancelarComprobacion = true }

    /// Qué se ocultaría por no estar en castellano: (sección, grupos, elementos).
    func propuestaIdioma() -> [(String, [Grupo], [Item])] {
        guard let l = lista else { return [] }
        return l.secciones.filter { tiene($0) }.map { sec in
            let og = Almacen.ocultos(l.id, sec, "g"), oc = Almacen.ocultos(l.id, sec, "c")
            let gs = grupos(sec).filter { !og.contains($0.id) && Idioma.de($0.nombre, esGrupo: true) == "otro" }
            let fuera = Set(gs.map { $0.id })
            let its = items(sec).filter { !oc.contains($0.id) && !og.contains($0.grupoId) && !fuera.contains($0.grupoId) && Idioma.de($0.nombre, esGrupo: false) == "otro" }
            return (sec, gs, its)
        }
    }
}

/// Prueba si un canal emite: pide el principio de la emisión y mira que llegue vídeo o una lista HLS.
enum Comprobador {
    static let sesion: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 7
        c.timeoutIntervalForResource = 12
        return URLSession(configuration: c)
    }()

    static func funciona(_ l: Lista, _ item: Item) async -> Bool {
        guard let u = URL(string: Fuente.url(l, "tv", item)) else { return false }
        var req = URLRequest(url: u, timeoutInterval: 7)
        req.setValue(Fuente.agente(l), forHTTPHeaderField: "User-Agent")
        do {
            let (bytes, resp) = try await sesion.bytes(for: req)
            defer { bytes.task.cancel() }
            guard let h = resp as? HTTPURLResponse, (200..<300).contains(h.statusCode) else { return false }
            var buf: [UInt8] = []
            buf.reserveCapacity(2048)
            for try await b in bytes {
                buf.append(b)
                if buf.count >= 2048 { break }
            }
            if buf.isEmpty { return false }
            let inicio = String(decoding: buf.prefix(512), as: UTF8.self)
            if inicio.contains("#EXTM3U") { return inicio.contains("#EXT-X-") || inicio.contains("#EXTINF") }
            if (h.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased().contains("text/html") { return false }
            return true
        } catch {
            return false
        }
    }
}
