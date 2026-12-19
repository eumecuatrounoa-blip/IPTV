import SwiftUI

struct Estante: Identifiable {
    let id: String
    let titulo: String
    let items: [Item]
    var progreso: [String: Double] = [:]
    var seguir = false
}

/// Películas y series al estilo de las plataformas: un destacado arriba y filas de tarjetas horizontales.
struct VodView: View {
    let sec: String
    @EnvironmentObject var estado: Estado
    @State private var camino = NavigationPath()

    var body: some View {
        NavigationStack(path: $camino) {
            contenido
                .navigationBarHidden(true)
                .navigationDestination(for: Estante.self) { e in RejillaView(estante: e, sec: sec) { abrir($0) } }
                .navigationDestination(for: SerieElegida.self) { s in SerieView(serie: s.item, reanudar: s.reanudar) }
        }
    }

    @ViewBuilder private var contenido: some View {
        let _ = estado.version
        let todos = estado.visibles(sec)
        let estantes = calcularEstantes(todos)
        let destacado = todos.first { !$0.logo.isEmpty } ?? todos.first
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 8) {
                if let d = destacado, let l = estado.lista {
                    Destacado(item: d, lista: l, sec: sec) { abrir(d) }
                        .padding(.horizontal, 28).padding(.top, 22).padding(.bottom, 10)
                } else {
                    Cabecera(titulo: Secciones.titulo(sec)).padding(.horizontal, 28).padding(.top, 22)
                }
                if todos.isEmpty {
                    Vacio(texto: estado.tiene(sec) ? "No hay nada visible en esta sección" : "Cargando…").frame(height: 300)
                }
                ForEach(estantes) { e in
                    FilaEstante(estante: e, sec: sec) { item in abrir(item, seguir: e.seguir) } quitar: { item in
                        if let l = estado.lista { Historial.quitar(l.id, sec, item.id); estado.refrescar() }
                    }
                }
            }
            .padding(.bottom, 30)
        }
    }

    private func calcularEstantes(_ todos: [Item]) -> [Estante] {
        guard let l = estado.lista else { return [] }
        var filas: [Estante] = []
        let hist = Historial.todos(l.id).filter { $0.sec == sec }
        if !hist.isEmpty {
            let porId = Dictionary(estado.items(sec).map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
            let its = hist.map { v in porId[v.id] ?? Item(id: v.id, nombre: v.nombre, grupoId: "", logo: v.logo) }
            var prog: [String: Double] = [:]
            for v in hist { prog[v.id] = v.dur > 0 ? v.progreso : 0.02 }
            filas.append(Estante(id: "seguir", titulo: "Seguir viendo", items: its, progreso: prog, seguir: true))
        }
        let mejores = Array(todos.filter { $0.nota > 0 }.prefix(40))
        if mejores.count >= 5 { filas.append(Estante(id: "mejores", titulo: "Mejor valoradas", items: mejores)) }
        var porGrupo: [String: [Item]] = [:]
        for it in todos { porGrupo[it.grupoId, default: []].append(it) }
        for g in estado.gruposVisibles(sec) {
            if let its = porGrupo[g.id], !its.isEmpty { filas.append(Estante(id: "g:" + g.id, titulo: g.nombre, items: its)) }
        }
        return filas
    }

    private func abrir(_ item: Item, seguir: Bool = false) {
        guard let l = estado.lista else { return }
        if sec == "series" {
            camino.append(SerieElegida(item: item, reanudar: seguir))
        } else {
            estado.reproduccion = Reproduccion(lista: l, sec: "pelis", items: [item], indice: 0)
        }
    }
}

struct SerieElegida: Identifiable, Hashable {
    let item: Item
    let reanudar: Bool
    var id: String { item.id }
}

extension Estante: Hashable {
    static func == (a: Estante, b: Estante) -> Bool { a.id == b.id }
    func hash(into h: inout Hasher) { h.combine(id) }
}

/// Fila horizontal de tarjetas con su título y «Ver todo».
struct FilaEstante: View {
    let estante: Estante
    let sec: String
    let abrir: (Item) -> Void
    let quitar: (Item) -> Void
    @EnvironmentObject var estado: Estado

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(estante.titulo).font(.system(size: 22, weight: .bold)).foregroundColor(Paleta.texto).lineLimit(1)
                Text("\(estante.items.count)").font(.system(size: 14)).foregroundColor(Paleta.suave)
                Spacer()
                if estante.items.count > 12 {
                    NavigationLink(value: estante) {
                        HStack(spacing: 4) { Text("Ver todo"); Image(systemName: "chevron.right") }
                            .font(.system(size: 15, weight: .semibold)).foregroundColor(Paleta.acento)
                    }
                }
            }
            .padding(.horizontal, 28)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 18) {
                    ForEach(estante.items.prefix(60)) { it in
                        Tarjeta(item: it, sec: sec, progreso: estante.progreso[it.id])
                            .onTapGesture { abrir(it) }
                            .contextMenu {
                                if estante.seguir {
                                    Button(role: .destructive) { quitar(it) } label: { Label("Quitar de «Seguir viendo»", systemImage: "xmark") }
                                }
                                Button(role: .destructive) { estado.ocultar(sec, [it.id]) } label: { Label("Ocultar", systemImage: "eye.slash") }
                            }
                    }
                }
                .padding(.horizontal, 28).padding(.vertical, 6)
            }
        }
        .padding(.vertical, 8)
    }
}

/// Tarjeta horizontal (16:9) estilo Apple TV: imagen panorámica y título encima.
/// Sin panorámica: el cartel desenfocado de fondo y entero a un lado.
struct Tarjeta: View {
    let item: Item
    let sec: String
    var progreso: Double? = nil
    var ancho: CGFloat = 268
    @EnvironmentObject var estado: Estado
    @State private var fondo: String?

    var body: some View {
        let tv = Logos.tituloVod(item.nombre)
        let titulo = tv.0, anio = tv.1
        let alto = ancho * 9 / 16
        VStack(alignment: .leading, spacing: 7) {
            ZStack(alignment: .bottomLeading) {
                Paleta.superficie2
                if let f = fondo, !f.isEmpty {
                    Imagen(url: f, maximo: 700)
                } else if item.logo.hasPrefix("http") {
                    Imagen(url: item.logo, maximo: 400).blur(radius: 18).overlay(Color.black.opacity(0.35))
                    HStack { Spacer(); Imagen(url: item.logo, modo: .fit, maximo: 400).padding(.vertical, 8).padding(.trailing, 10) }
                }
                LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .center, endPoint: .bottom)
                Text(titulo).font(.system(size: 16, weight: .bold)).foregroundColor(.white).lineLimit(2)
                    .shadow(color: .black.opacity(0.6), radius: 3, y: 1)
                    .padding(.horizontal, 12).padding(.bottom, progreso != nil ? 16 : 12)
                    .frame(maxWidth: fondo?.isEmpty == false ? .infinity : ancho * 0.62, alignment: .leading)
                if let p = progreso {
                    BarraProgreso(valor: p, color: Paleta.directo).frame(height: 3).padding(.horizontal, 12).padding(.bottom, 7)
                }
            }
            .frame(width: ancho, height: alto)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
            .shadow(color: .black.opacity(0.25), radius: 8, y: 4)
            Text(datos(anio)).font(.system(size: 13)).foregroundColor(Paleta.suave).lineLimit(1)
                .frame(width: ancho, alignment: .leading)
        }
        .contentShape(Rectangle())
        .task(id: item.id) {
            guard let l = estado.lista else { return }
            try? await Task.sleep(nanoseconds: 150_000_000)
            if Task.isCancelled { return }
            let f = await Fondos.shared.de(l, sec, item.id)
            if !Task.isCancelled { fondo = f }
        }
    }

    private func datos(_ anio: String?) -> String {
        var p: [String] = []
        if let anio { p.append(anio) }
        if item.nota > 0 { p.append(String(format: "★ %.1f", item.nota)) }
        let g = estado.grupos(sec).first { $0.id == item.grupoId }?.nombre
        if let g, p.count < 2 { p.append(g) }
        return p.joined(separator: "  ·  ")
    }
}

/// El destacado: panorámica grande con título, datos y botón «Ver».
struct Destacado: View {
    let item: Item
    let lista: Lista
    let sec: String
    let abrir: () -> Void
    @State private var fondo: String?

    var body: some View {
        let tv = Logos.tituloVod(item.nombre)
        let titulo = tv.0, anio = tv.1
        ZStack(alignment: .bottomLeading) {
            Paleta.superficie2
            if let f = fondo, !f.isEmpty { Imagen(url: f, maximo: 1600) }
            else if item.logo.hasPrefix("http") {
                Imagen(url: item.logo, maximo: 600).blur(radius: 30).overlay(Color.black.opacity(0.3))
                HStack { Spacer(); Imagen(url: item.logo, modo: .fit, maximo: 800).padding(24) }
            }
            LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .center, endPoint: .bottom)
            LinearGradient(colors: [.black.opacity(0.55), .clear], startPoint: .leading, endPoint: .center)
            VStack(alignment: .leading, spacing: 10) {
                Text(Secciones.titulo(sec).uppercased()).font(.system(size: 13, weight: .bold)).foregroundColor(.white.opacity(0.75))
                Text(titulo).font(.system(size: 40, weight: .bold)).foregroundColor(.white).lineLimit(2)
                Text([anio, item.nota > 0 ? String(format: "★ %.1f", item.nota) : nil].compactMap { $0 }.joined(separator: "  ·  "))
                    .font(.system(size: 15, weight: .medium)).foregroundColor(.white.opacity(0.85))
                BotonCristal(titulo: sec == "series" ? "Ver serie" : "Ver", icono: "play.fill", principal: true, accion: abrir)
                    .padding(.top, 4)
            }
            .padding(30)
            .frame(maxWidth: 560, alignment: .leading)
        }
        .frame(height: 380)
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
        .task(id: item.id) { fondo = await Fondos.shared.de(lista, sec, item.id) }
    }
}

/// «Ver todo»: todas las tarjetas de un estante en rejilla.
struct RejillaView: View {
    let estante: Estante
    let sec: String
    let abrir: (Item) -> Void

    var body: some View {
        ScrollView {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 250), spacing: 18)], spacing: 22) {
                ForEach(estante.items) { it in
                    Tarjeta(item: it, sec: sec, progreso: estante.progreso[it.id], ancho: 250).onTapGesture { abrir(it) }
                }
            }
            .padding(28)
        }
        .background(FondoApp())
        .navigationTitle(estante.titulo)
    }
}
