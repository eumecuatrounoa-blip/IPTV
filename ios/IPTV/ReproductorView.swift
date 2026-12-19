import SwiftUI
import UIKit
import MobileVLCKit

/// Vista donde VLC pinta el vídeo. Con «rellenar» se amplía para cubrir la pantalla (recortando los bordes).
final class VistaVideo: UIView {
    let lienzo = UIView()
    var tamanoVideo: CGSize = .zero { didSet { if oldValue != tamanoVideo { setNeedsLayout() } } }
    var rellenar = false { didSet { if oldValue != rellenar { setNeedsLayout() } } }

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        clipsToBounds = true
        lienzo.backgroundColor = .black
        lienzo.isUserInteractionEnabled = false
        addSubview(lienzo)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) no se usa") }

    override func layoutSubviews() {
        super.layoutSubviews()
        lienzo.transform = .identity
        lienzo.frame = bounds
        guard rellenar, tamanoVideo.width > 0, tamanoVideo.height > 0, bounds.width > 0, bounds.height > 0 else { return }
        let kx = bounds.width / tamanoVideo.width, ky = bounds.height / tamanoVideo.height
        let k = max(kx, ky) / min(kx, ky)
        lienzo.transform = CGAffineTransform(scaleX: k, y: k)
    }
}

struct VideoVLC: UIViewRepresentable {
    let vista: VistaVideo
    func makeUIView(context: Context) -> VistaVideo { vista }
    func updateUIView(_ uiView: VistaVideo, context: Context) {}
}

/// Lógica del reproductor: VLC, reconexión automática, guía del canal y progreso de películas y episodios.
@MainActor
final class ControlReproductor: ObservableObject {
    let player = VLCMediaPlayer()
    let vista = VistaVideo()

    @Published var items: [Item] = []
    @Published var indice = 0
    @Published var tiempo: Double = 0
    @Published var duracion: Double = 0
    @Published var reproduciendo = false
    @Published var cargandoVideo = true
    @Published var rotulo: String?
    @Published var barra = true
    @Published var panel = false
    @Published var programas: [Programa]?
    @Published var ocupada: Int?
    @Published var rellenar = UserDefaults.standard.bool(forKey: "rellenar") {
        didSet { vista.rellenar = rellenar; UserDefaults.standard.set(rellenar, forKey: "rellenar") }
    }

    private(set) var r: Reproduccion?
    private weak var estado: Estado?
    private var reloj: Timer?
    private var reintentos = 0
    private var reintentosVod = 0
    private var probadas = Set<String>()
    private var intento = 0
    private var reconectando = false
    private var aProposito = true
    private var ultimoTiempo: Double = -1
    private var ultimoAvance = Date()
    private var abiertoEn = Date()
    private var turno = 0
    private var tareaBarra: Task<Void, Never>?
    private var tareaRotulo: Task<Void, Never>?
    private var ultimoGuardado = Date()
    private var audioElegido = false
    private var reanudarEn: Double = 0
    private var cerrado = false

    var sec: String { r?.sec ?? "tv" }
    var esDirecto: Bool { sec == "tv" }
    var actual: Item? { items.indices.contains(indice) ? items[indice] : nil }

    init() {
        player.drawable = vista.lienzo
    }

    func configurar(_ r: Reproduccion, _ e: Estado) {
        guard self.r == nil else { return }
        self.r = r
        estado = e
        items = r.items
        indice = min(max(r.indice, 0), max(r.items.count - 1, 0))
        vista.rellenar = rellenar
        UIApplication.shared.isIdleTimerDisabled = true
        reloj = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.tic() }
        }
        // Películas y episodios: si se dejaron a medias, se sigue por donde se iba.
        if let it = actual, let l = estado?.lista, !esDirecto {
            if sec == "pelis", let v = Historial.de(l.id, "pelis", it.id), Historial.reanudable(v.pos, v.dur) { reanudarEn = v.pos }
            if sec == "episodio", !r.serieId.isEmpty, let p = Historial.episodios(l.id, r.serieId)[it.id], p.count == 2,
               Historial.reanudable(p[0], p[1]) { reanudarEn = p[0] }
        }
        comprobarYEmpezar()
    }

    /// Antes de abrir la emisión se mira cuántas conexiones de la cuenta están en uso: si ya están todas, no se abre otra.
    func comprobarYEmpezar() {
        guard let r else { return }
        ocupada = nil
        guard r.lista.esXtream else { abrirActual(); return }
        turno += 1
        let mio = turno
        mostrarRotulo("Comprobando conexiones…", 2)
        Task {
            var c = await Fuente.conexiones(r.lista)
            if let x = c, x.enUso >= x.maximo {
                try? await Task.sleep(nanoseconds: 4_000_000_000)
                c = await Fuente.conexiones(r.lista)
            }
            guard mio == turno, !cerrado else { return }
            if let x = c, x.enUso >= x.maximo { ocupada = x.maximo } else { abrirActual() }
        }
    }

    private func abrirActual() {
        guard let r, let it = actual, let u = URL(string: Fuente.url(r.lista, sec, it)) else { return }
        aProposito = false
        let m = VLCMedia(url: u)
        m.addOption(":http-user-agent=" + Fuente.agente(r.lista))
        m.addOption(":network-caching=" + (esDirecto ? "1500" : "3000"))
        m.addOption(":http-reconnect")
        if reanudarEn > 0 {
            m.addOption(":start-time=\(Int(reanudarEn))")
            mostrarRotulo("Continuando donde lo dejaste (" + Texto.duracion(reanudarEn) + ")", 4)
            reanudarEn = 0
        }
        player.media = m
        player.play()
        cargandoVideo = true
        audioElegido = false
        ultimoTiempo = -1
        ultimoAvance = Date()
        abiertoEn = Date()
        tiempo = 0
        duracion = 0
        presentar()
    }

    private func detener() {
        aProposito = true
        if player.isPlaying || player.state != .stopped { player.stop() }
    }

    /// Se llama cada medio segundo: tiempo, estado y detección de cortes.
    private func tic() {
        guard !cerrado else { return }
        let st = player.state
        let t = Double((player.time as VLCTime?)?.intValue ?? 0) / 1000
        let d = Double((player.media?.length as VLCTime?)?.intValue ?? 0) / 1000
        reproduciendo = player.isPlaying
        if d > 0 { duracion = d }
        vista.tamanoVideo = player.videoSize
        if t > 0 && t != ultimoTiempo {
            tiempo = t
            ultimoTiempo = t
            ultimoAvance = Date()
            if cargandoVideo { cargandoVideo = false }
            if Date().timeIntervalSince(abiertoEn) > 8 { reintentos = 0; reintentosVod = 0 }
            if !audioElegido { audioElegido = true; elegirAudioCastellano() }
        }
        if !esDirecto, Date().timeIntervalSince(ultimoGuardado) > 10 { ultimoGuardado = Date(); guardarProgreso() }
        guard !aProposito, !reconectando, ocupada == nil, Date().timeIntervalSince(abiertoEn) > 2.5 else { return }
        switch st {
        case .error:
            fallo()
        case .ended, .stopped:
            if esDirecto { fallo() }
            else if duracion > 0 && tiempo >= duracion - 8 { terminado() }
            else if duracion == 0 && tiempo > 60 { terminado() }
            else { fallo() }
        case .paused:
            ultimoAvance = Date()
        default:
            // Vigilancia: si el vídeo deja de avanzar demasiado tiempo, se trata como un corte.
            let limite: TimeInterval = esDirecto ? 20 : 35
            if Date().timeIntervalSince(ultimoAvance) > limite { fallo() }
        }
    }

    private func fallo() {
        if esDirecto { reconectar(); return }
        if reintentosVod < 2 {
            reintentosVod += 1
            reanudarEn = tiempo > 5 ? tiempo : 0
            detener()
            mostrarRotulo("Reconectando…", 3)
            Task {
                try? await Task.sleep(nanoseconds: 1_500_000_000)
                if !cerrado { abrirActual() }
            }
        } else {
            detener()
            cargandoVideo = false
            mostrarRotulo("No se puede reproducir este vídeo", 6)
        }
    }

    /// El canal ha fallado: se cierra la conexión, se espera a que el servidor la dé por terminada y se reintenta
    /// dos veces; si sigue sin ir, se pasa a otra versión del mismo canal (otra calidad), aunque esté oculta.
    private func reconectar() {
        guard !reconectando, let item = actual else { return }
        let i = indice
        probadas.insert(item.id)
        detener()
        reconectando = true
        intento += 1
        let mio = intento
        let cambiar = reintentos >= 2
        if !cambiar { reintentos += 1 }
        mostrarRotulo(cambiar ? "Buscando otra calidad del canal…" : "Reconectando…", 8)
        let canales = estado?.items("tv") ?? []
        Task {
            var alt: Item? = nil
            if cambiar {
                var grupo: [Item] = Orden.candidatas(canales).first { g in g.contains { $0.id == item.id } } ?? []
                if grupo.isEmpty {
                    let n = Orden.limpiar(item.nombre)
                    if !n.isEmpty {
                        grupo = canales.filter { Orden.limpiar($0.nombre) == n }.sorted { Orden.rango($0.nombre) < Orden.rango($1.nombre) }
                    }
                }
                alt = grupo.first { !probadas.contains($0.id) && $0.id != item.id }
            }
            if !cambiar || alt != nil { await esperarConexionLibre() }
            guard mio == intento, !cerrado else { return }
            reconectando = false
            guard indice == i else { return }
            if !cambiar { abrirActual(); return }
            guard let a = alt else {
                cargandoVideo = false
                mostrarRotulo("Este canal no emite ahora mismo", 5)
                return
            }
            probadas.insert(a.id)
            reintentos = 0
            mostrarRotulo("Cambiando a otra calidad: " + a.nombre, 4)
            items[i] = a
            abrirActual()
        }
    }

    /// Espera a que el servidor libere la conexión anterior: unos segundos y, con Xtream, hasta ver una libre.
    private func esperarConexionLibre() async {
        try? await Task.sleep(nanoseconds: 3_000_000_000)
        guard let l = r?.lista, l.esXtream else { return }
        for _ in 0..<8 {
            guard let c = await Fuente.conexiones(l) else { return }
            if c.enUso < c.maximo { return }
            try? await Task.sleep(nanoseconds: 3_000_000_000)
        }
    }

    // MARK: Cambiar de canal o episodio

    func cambiarA(_ pos: Int) {
        guard items.indices.contains(pos) else { return }
        guardarProgreso()
        reintentos = 0
        reintentosVod = 0
        probadas.removeAll()
        intento += 1
        reconectando = false
        detener()
        indice = pos
        panel = false
        abrirActual()
    }

    func zapear(_ paso: Int) {
        guard !items.isEmpty else { return }
        cambiarA(((indice + paso) % items.count + items.count) % items.count)
    }

    private func terminado() {
        guard let it = actual else { return }
        registrar(it, 1, 1)
        if sec == "episodio", indice + 1 < items.count {
            cambiarA(indice + 1)
        } else {
            cerrar()
        }
    }

    // MARK: Información

    private func presentar() {
        guard let r, let it = actual else { return }
        Almacen.guardarUltimo(r.lista.id, sec, it.id)
        if !esDirecto {
            mostrarRotulo(sec == "pelis" ? Logos.titulo(it.nombre) : it.nombre, 3.5)
            mostrarBarra()
            return
        }
        programas = Guia.rapida(r.lista, it)
        if programas == nil && Guia.disponible(r.lista) {
            let i = indice
            Task {
                let ps = await Guia.shared.de(r.lista, it)
                if indice == i { programas = ps }
            }
        }
        mostrarBarra()
    }

    func mostrarBarra() {
        withAnimation(.easeOut(duration: 0.2)) { barra = true }
        tareaBarra?.cancel()
        tareaBarra = Task {
            try? await Task.sleep(nanoseconds: (esDirecto ? 6 : 4) * 1_000_000_000)
            if Task.isCancelled { return }
            if esDirecto || reproduciendo { withAnimation(.easeIn(duration: 0.3)) { barra = false } }
        }
    }

    func alternarBarra() {
        if panel { panel = false; return }
        if barra { tareaBarra?.cancel(); withAnimation { barra = false } } else { mostrarBarra() }
    }

    func mostrarRotulo(_ t: String, _ segundos: Double = 3.5) {
        withAnimation { rotulo = t }
        tareaRotulo?.cancel()
        tareaRotulo = Task {
            try? await Task.sleep(nanoseconds: UInt64(segundos * 1_000_000_000))
            if !Task.isCancelled { withAnimation { rotulo = nil } }
        }
    }

    // MARK: Controles de película

    func pausaOPlay() {
        if player.isPlaying { player.pause() } else { player.play() }
        mostrarBarra()
    }

    func saltar(_ s: Int32) {
        if s > 0 { player.jumpForward(s) } else { player.jumpBackward(-s) }
        ultimoAvance = Date()
        mostrarBarra()
    }

    func ir(a seg: Double) {
        player.time = VLCTime(int: Int32(seg * 1000))
        tiempo = seg
        ultimoAvance = Date()
        mostrarBarra()
    }

    // MARK: Pistas

    struct Pista: Identifiable { let id: Int32; let nombre: String }

    func pistasAudio() -> [Pista] {
        let n = (player.audioTrackNames as? [Any] ?? []).map { "\($0)" }
        let i = (player.audioTrackIndexes as? [Any] ?? []).compactMap { ($0 as? NSNumber)?.int32Value }
        return zip(i, n).map { Pista(id: $0.0, nombre: $0.1) }
    }

    func pistasSubtitulos() -> [Pista] {
        let n = (player.videoSubTitlesNames as? [Any] ?? []).map { "\($0)" }
        let i = (player.videoSubTitlesIndexes as? [Any] ?? []).compactMap { ($0 as? NSNumber)?.int32Value }
        return zip(i, n).map { Pista(id: $0.0, nombre: $0.1) }
    }

    var audioActual: Int32 { player.currentAudioTrackIndex }
    var subtituloActual: Int32 { player.currentVideoSubTitleIndex }
    func ponerAudio(_ i: Int32) { player.currentAudioTrackIndex = i }
    func ponerSubtitulo(_ i: Int32) { player.currentVideoSubTitleIndex = i }

    private func elegirAudioCastellano() {
        let pistas = pistasAudio()
        guard pistas.count > 2 else { return }   // la primera es «Desactivar»
        let claves = ["castellano", "español", "espanol", "spanish", "spa", "esp", "[es]"]
        if let p = pistas.first(where: { p in claves.contains { p.nombre.lowercased().contains($0) } && !p.nombre.lowercased().contains("lat") }) {
            if p.id != player.currentAudioTrackIndex { player.currentAudioTrackIndex = p.id }
        }
    }

    // MARK: Progreso

    func guardarProgreso() {
        guard !esDirecto, let it = actual, tiempo >= 5 else { return }
        registrar(it, tiempo, duracion)
    }

    private func registrar(_ item: Item, _ pos: Double, _ dur: Double) {
        guard let r else { return }
        let l = r.lista.id
        if sec == "pelis" {
            if Historial.terminado(pos, dur) { Historial.quitar(l, "pelis", item.id) }
            else { Historial.guardar(l, Visto(sec: "pelis", id: item.id, nombre: item.nombre, logo: item.logo, pos: pos, dur: dur)) }
        } else if sec == "episodio" && !r.serieId.isEmpty {
            Historial.guardarEpisodio(l, r.serieId, item.id, pos, dur)
            if Historial.terminado(pos, dur) {
                if let i = items.firstIndex(where: { $0.id == item.id }), i + 1 < items.count {
                    let s = items[i + 1]
                    Historial.guardar(l, Visto(sec: "series", id: r.serieId, nombre: r.serieNombre, logo: r.seriePortada, episodio: s.id, episodioNombre: s.nombre))
                } else { Historial.quitar(l, "series", r.serieId) }
            } else {
                Historial.guardar(l, Visto(sec: "series", id: r.serieId, nombre: r.serieNombre, logo: r.seriePortada,
                                           episodio: item.id, episodioNombre: item.nombre, pos: pos, dur: dur))
            }
        }
    }

    func cerrar() {
        guard !cerrado else { return }
        guardarProgreso()
        cerrado = true
        turno += 1
        intento += 1
        reloj?.invalidate()
        reloj = nil
        tareaBarra?.cancel()
        tareaRotulo?.cancel()
        detener()
        UIApplication.shared.isIdleTimerDisabled = false
        estado?.refrescar()
        estado?.reproduccion = nil
    }
}

/// Reproductor a pantalla completa. Directo: barra de información abajo, deslizar para cambiar de canal y panel de canales.
/// Películas y episodios: controles completos.
struct ReproductorView: View {
    let r: Reproduccion
    @EnvironmentObject var estado: Estado
    @StateObject private var c = ControlReproductor()
    @State private var guiaDe: Item?
    @State private var arrastrando = false
    @State private var posArrastre: Double = 0

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoVLC(vista: c.vista).ignoresSafeArea()
            Color.clear.contentShape(Rectangle()).ignoresSafeArea()
                .onTapGesture { c.alternarBarra() }
                .gesture(DragGesture(minimumDistance: 40).onEnded { g in
                    guard c.esDirecto, abs(g.translation.height) > abs(g.translation.width) else { return }
                    // Deslizar hacia arriba = canal siguiente; hacia abajo = anterior.
                    c.zapear(g.translation.height < 0 ? 1 : -1)
                })
            if c.cargandoVideo && c.ocupada == nil { ProgressView().controlSize(.large).tint(.white) }
            if c.esDirecto { capaDirecto } else { capaVod }
            if let t = c.rotulo {
                VStack {
                    Text(t).font(.system(size: 17, weight: .semibold)).foregroundColor(.white)
                        .padding(.horizontal, 20).padding(.vertical, 12).cristal(22)
                        .padding(.top, 30)
                    Spacer()
                }
                .allowsHitTesting(false)
                .transition(.opacity)
            }
        }
        .environment(\.colorScheme, .dark)
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        .onAppear { c.configurar(r, estado) }
        .onDisappear { c.cerrar() }
        .sheet(item: $guiaDe) { it in GuiaCanalView(lista: r.lista, item: it) }
        .alert("La lista se está viendo en otro aparato", isPresented: Binding(get: { c.ocupada != nil }, set: { _ in })) {
            Button("Reintentar") { c.comprobarYEmpezar() }
            Button("Salir", role: .cancel) { c.cerrar() }
        } message: {
            let n = c.ocupada ?? 1
            Text("Tu cuenta permite \(n == 1 ? "1 conexión" : "\(n) conexiones") a la vez y ya están en uso. Para la reproducción en el otro aparato, espera unos segundos y pulsa Reintentar.\n\nSi se abriera otra, el servidor podría cortar o bloquear la cuenta.")
        }
    }

    // MARK: Directo

    private var capaDirecto: some View {
        ZStack {
            if c.barra && !c.panel {
                VStack {
                    HStack(spacing: 12) {
                        botonRedondo("xmark") { c.cerrar() }
                        Spacer()
                        menuOpciones
                    }
                    .padding(.horizontal, 24).padding(.top, 20)
                    Spacer()
                    if let it = c.actual { banner(it) }
                }
                .transition(.opacity)
            }
            if c.panel {
                HStack {
                    panelCanales.frame(width: 400).padding(20)
                    Spacer()
                }
                .transition(.move(edge: .leading).combined(with: .opacity))
            }
        }
    }

    private func banner(_ it: Item) -> some View {
        let a = Guia.actual(c.programas)
        let s = Guia.siguiente(c.programas)
        return HStack(alignment: .center, spacing: 20) {
            LogoCanal(item: it, ancho: 132, alto: 80)
            VStack(alignment: .leading, spacing: 7) {
                HStack(spacing: 12) {
                    Text("\(c.indice + 1)  \(Logos.nombre(it.nombre))").font(.system(size: 24, weight: .bold)).foregroundColor(.white).lineLimit(1)
                    Text("EN DIRECTO").font(.system(size: 12, weight: .heavy)).foregroundColor(.white)
                        .padding(.horizontal, 8).padding(.vertical, 4).background(Capsule().fill(Paleta.directo))
                }
                if let a {
                    Text(a.titulo).font(.system(size: 19, weight: .medium)).foregroundColor(.white.opacity(0.92)).lineLimit(1)
                    HStack(spacing: 10) {
                        Text(Texto.hora(a.inicio)).font(.system(size: 13).monospacedDigit()).foregroundColor(.white.opacity(0.7))
                        BarraProgreso(valor: a.progreso, color: .white).frame(height: 4)
                        Text(Texto.hora(a.fin)).font(.system(size: 13).monospacedDigit()).foregroundColor(.white.opacity(0.7))
                    }
                    .frame(maxWidth: 520)
                } else {
                    Text(c.programas == nil && Guia.disponible(r.lista) ? "Cargando programación…" : (Guia.disponible(r.lista) ? "Sin información de programación" : ""))
                        .font(.system(size: 17)).foregroundColor(.white.opacity(0.7))
                }
                if let s {
                    Text("A continuación   " + Texto.hora(s.inicio) + "  ·  " + s.titulo).font(.system(size: 14)).foregroundColor(.white.opacity(0.7)).lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            VStack(spacing: 10) {
                BotonCristal(titulo: "Canales", icono: "list.bullet") { withAnimation(.easeOut(duration: 0.25)) { c.panel = true } }
                if Guia.disponible(r.lista) { BotonCristal(titulo: "Guía", icono: "calendar") { guiaDe = it } }
            }
        }
        .padding(22)
        .cristal(28)
        .padding(.horizontal, 24).padding(.bottom, 24)
    }

    private var panelCanales: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text("Canales").font(.system(size: 22, weight: .bold)).foregroundColor(.white)
                Spacer()
                botonRedondo("xmark") { withAnimation { c.panel = false } }
            }
            .padding(16)
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 6) {
                        ForEach(Array(c.items.enumerated()), id: \.offset) { i, it in
                            Button { c.cambiarA(i) } label: {
                                HStack(spacing: 12) {
                                    Text("\(i + 1)").font(.system(size: 14, weight: .semibold).monospacedDigit())
                                        .foregroundColor(i == c.indice ? .black.opacity(0.6) : .white.opacity(0.6)).frame(width: 34, alignment: .trailing)
                                    LogoCanal(item: it, ancho: 64, alto: 40)
                                    Text(Logos.nombre(it.nombre)).font(.system(size: 16, weight: .semibold))
                                        .foregroundColor(i == c.indice ? .black : .white).lineLimit(1)
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 10).padding(.vertical, 6)
                                .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(i == c.indice ? Color.white : Color.clear))
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .id(i)
                        }
                    }
                    .padding(.horizontal, 10).padding(.bottom, 16)
                }
                .onAppear { proxy.scrollTo(c.indice, anchor: .center) }
            }
        }
        .frame(maxHeight: .infinity)
        .cristal(26)
    }

    // MARK: Películas y episodios

    private var capaVod: some View {
        ZStack {
            if c.barra {
                LinearGradient(colors: [.black.opacity(0.6), .clear, .clear, .black.opacity(0.7)], startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea().allowsHitTesting(false)
                VStack {
                    HStack(spacing: 14) {
                        botonRedondo("xmark") { c.cerrar() }
                        Text(titulo).font(.system(size: 20, weight: .semibold)).foregroundColor(.white).lineLimit(1)
                        Spacer()
                        if r.sec == "episodio", c.indice + 1 < c.items.count {
                            BotonCristal(titulo: "Siguiente episodio", icono: "forward.end.fill") { c.cambiarA(c.indice + 1) }
                        }
                        menuOpciones
                    }
                    .padding(.horizontal, 24).padding(.top, 20)
                    Spacer()
                    HStack(spacing: 50) {
                        botonGrande("gobackward.10", 40) { c.saltar(-10) }
                        botonGrande(c.reproduciendo ? "pause.fill" : "play.fill", 52) { c.pausaOPlay() }
                        botonGrande("goforward.10", 40) { c.saltar(10) }
                    }
                    Spacer()
                    VStack(spacing: 6) {
                        Slider(value: Binding(get: { arrastrando ? posArrastre : c.tiempo },
                                              set: { posArrastre = $0 }),
                               in: 0...max(c.duracion, 1),
                               onEditingChanged: { editando in
                                   if editando { posArrastre = c.tiempo; arrastrando = true; c.mostrarBarra() }
                                   else { c.ir(a: posArrastre); arrastrando = false }
                               })
                            .tint(.white)
                        HStack {
                            Text(Texto.duracion(arrastrando ? posArrastre : c.tiempo))
                            Spacer()
                            Text(c.duracion > 0 ? "-" + Texto.duracion(max(c.duracion - (arrastrando ? posArrastre : c.tiempo), 0)) : "")
                        }
                        .font(.system(size: 14, weight: .medium).monospacedDigit()).foregroundColor(.white.opacity(0.85))
                    }
                    .padding(.horizontal, 20).padding(.vertical, 14)
                    .cristal(24)
                    .padding(.horizontal, 24).padding(.bottom, 24)
                }
                .transition(.opacity)
            }
        }
    }

    private var titulo: String {
        guard let it = c.actual else { return "" }
        return r.sec == "pelis" ? Logos.titulo(it.nombre) : (r.serieNombre.isEmpty ? it.nombre : r.serieNombre + " · " + it.nombre)
    }

    // MARK: Piezas

    private var menuOpciones: some View {
        Menu {
            let audio = c.pistasAudio()
            if !audio.isEmpty {
                Section("Audio") {
                    ForEach(audio) { p in
                        Button { c.ponerAudio(p.id) } label: { if p.id == c.audioActual { Label(p.nombre, systemImage: "checkmark") } else { Text(p.nombre) } }
                    }
                }
            }
            let subs = c.pistasSubtitulos()
            if !subs.isEmpty {
                Section("Subtítulos") {
                    ForEach(subs) { p in
                        Button { c.ponerSubtitulo(p.id) } label: { if p.id == c.subtituloActual { Label(p.nombre, systemImage: "checkmark") } else { Text(p.nombre) } }
                    }
                }
            }
            Section("Imagen") {
                Button { c.rellenar = false } label: { if !c.rellenar { Label("Ajustar", systemImage: "checkmark") } else { Text("Ajustar") } }
                Button { c.rellenar = true } label: { if c.rellenar { Label("Rellenar", systemImage: "checkmark") } else { Text("Rellenar") } }
            }
        } label: {
            Image(systemName: "ellipsis").font(.system(size: 18, weight: .bold)).foregroundColor(.white)
                .frame(width: 48, height: 48).cristal(24)
        }
    }

    private func botonRedondo(_ icono: String, _ accion: @escaping () -> Void) -> some View {
        Button(action: accion) {
            Image(systemName: icono).font(.system(size: 18, weight: .bold)).foregroundColor(.white)
                .frame(width: 48, height: 48).cristal(24)
        }
        .buttonStyle(.plain)
    }

    private func botonGrande(_ icono: String, _ tam: CGFloat, _ accion: @escaping () -> Void) -> some View {
        Button(action: accion) {
            Image(systemName: icono).font(.system(size: tam, weight: .semibold)).foregroundColor(.white)
                .frame(width: tam * 2, height: tam * 2).cristal(tam)
        }
        .buttonStyle(.plain)
    }
}
