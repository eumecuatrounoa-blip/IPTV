import SwiftUI
import UIKit

/// Imágenes panorámicas (fondos) de películas y series para las tarjetas horizontales.
/// Series: llegan con la lista (backdrop_path). Películas: se piden una a una (get_vod_info) y se guardan.
actor Fondos {
    static let shared = Fondos()
    private var mapa: [String: String] = [:]
    private var cargadas = Set<String>()
    private var pedidas = Set<String>()
    private var guardarPendiente = false

    static func primera(_ v: Any?) -> String {
        if let a = v as? [Any] { return a.compactMap { $0 as? String }.first { $0.hasPrefix("http") } ?? "" }
        if let s = v as? String, s.hasPrefix("http") { return s }
        return ""
    }

    private func archivo(_ lista: String) -> URL { Cache.carpeta.appendingPathComponent("fondos_\(lista).json") }

    private func cargar(_ lista: String) {
        guard !cargadas.contains(lista) else { return }
        cargadas.insert(lista)
        if let d = try? Data(contentsOf: archivo(lista)), let m = try? JSONDecoder().decode([String: String].self, from: d) {
            for (k, v) in m where mapa["\(lista)|\(k)"] == nil { mapa["\(lista)|\(k)"] = v }
        }
    }

    private func guardarLuego(_ lista: String) {
        guard !guardarPendiente else { return }
        guardarPendiente = true
        Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            self.guardar(lista)
        }
    }

    private func guardar(_ lista: String) {
        guardarPendiente = false
        let pre = "\(lista)|"
        var m: [String: String] = [:]
        for (k, v) in mapa where k.hasPrefix(pre) { m[String(k.dropFirst(pre.count))] = v }
        if let d = try? JSONEncoder().encode(m) { try? d.write(to: archivo(lista), options: .atomic) }
    }

    func ponerVarios(_ lista: String, _ sec: String, _ fondos: [String: String]) {
        guard !fondos.isEmpty else { return }
        cargar(lista)
        for (id, url) in fondos { mapa["\(lista)|\(sec):\(id)"] = url }
        guardarLuego(lista)
    }

    /// El fondo de un elemento; si es una película Xtream y no se conoce, se pide al servidor.
    func de(_ l: Lista, _ sec: String, _ id: String) async -> String {
        cargar(l.id)
        let clave = "\(l.id)|\(sec):\(id)"
        if let u = mapa[clave] { return u }
        guard l.esXtream, sec == "pelis", !pedidas.contains(clave) else { return "" }
        pedidas.insert(clave)
        do {
            let o = try await Fuente.json(Fuente.api(l, "get_vod_info", "&vod_id=\(id)"), agente: Fuente.agente(l))
            let info = (o as? [String: Any])?["info"] as? [String: Any]
            let u = Fondos.primera(info?["backdrop_path"])
            mapa[clave] = u
            guardarLuego(l.id)
            return u
        } catch {
            pedidas.remove(clave)
            return ""
        }
    }
}

/// Descarga de imágenes con caché en memoria y en disco.
final class CargadorImagenes {
    static let shared = CargadorImagenes()
    private let memoria = NSCache<NSString, UIImage>()
    private let sesion: URLSession

    init() {
        memoria.countLimit = 400
        let c = URLSessionConfiguration.default
        c.urlCache = URLCache(memoryCapacity: 20_000_000, diskCapacity: 300_000_000, diskPath: "imagenes")
        c.requestCachePolicy = .returnCacheDataElseLoad
        c.httpMaximumConnectionsPerHost = 6
        c.timeoutIntervalForRequest = 20
        sesion = URLSession(configuration: c)
    }

    func enMemoria(_ url: String) -> UIImage? { memoria.object(forKey: url as NSString) }

    func cargar(_ url: String, maximo: CGFloat = 600) async -> UIImage? {
        if let i = memoria.object(forKey: url as NSString) { return i }
        guard let u = URL(string: url), url.hasPrefix("http") else { return nil }
        var req = URLRequest(url: u)
        req.setValue(Fuente.agentePorDefecto, forHTTPHeaderField: "User-Agent")
        guard let r = try? await sesion.data(for: req), let img = UIImage(data: r.0) else { return nil }
        let final = reducir(img, maximo)
        memoria.setObject(final, forKey: url as NSString)
        return final
    }

    private func reducir(_ img: UIImage, _ maximo: CGFloat) -> UIImage {
        let lado = max(img.size.width, img.size.height)
        guard lado > maximo else { return img }
        let k = maximo / lado
        let t = CGSize(width: img.size.width * k, height: img.size.height * k)
        let f = UIGraphicsImageRendererFormat.default()
        f.scale = 1
        return UIGraphicsImageRenderer(size: t, format: f).image { _ in img.draw(in: CGRect(origin: .zero, size: t)) }
    }
}

/// Imagen remota. modo: .fill recorta, .fit encaja.
struct Imagen: View {
    let url: String
    var modo: ContentMode = .fill
    var maximo: CGFloat = 600
    @State private var img: UIImage?

    var body: some View {
        ZStack {
            if let img {
                Image(uiImage: img).resizable().aspectRatio(contentMode: modo)
            } else {
                Color.clear
            }
        }
        .task(id: url) {
            if let m = CargadorImagenes.shared.enMemoria(url) { img = m; return }
            img = nil
            let r = await CargadorImagenes.shared.cargar(url, maximo: maximo)
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.2)) { img = r } }
        }
    }
}
