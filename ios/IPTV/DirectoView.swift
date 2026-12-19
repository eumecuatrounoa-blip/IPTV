import SwiftUI

/// TV en directo: canales con logo, programa actual, progreso y lo siguiente; grupos en botones arriba.
struct DirectoView: View {
    @EnvironmentObject var estado: Estado
    @State private var grupo: String? = nil
    @State private var guiaDe: Item?

    var body: some View {
        let _ = estado.version
        let canales = estado.visibles("tv", grupo)
        let grupos = gruposConCanales()
        VStack(alignment: .leading, spacing: 16) {
            Cabecera(titulo: "TV en directo", subtitulo: Secciones.unidades("tv", canales.count))
                .padding(.horizontal, 28).padding(.top, 22)
            if grupos.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        Chip(titulo: "Todos", elegido: grupo == nil) { grupo = nil }
                        ForEach(grupos) { g in Chip(titulo: g.nombre, elegido: grupo == g.id) { grupo = g.id } }
                    }
                    .padding(.horizontal, 28)
                }
            }
            if canales.isEmpty {
                Vacio(texto: estado.tiene("tv") ? "No hay canales visibles" : "Cargando canales…")
            } else {
                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 440), spacing: 14)], spacing: 14) {
                        ForEach(Array(canales.enumerated()), id: \.element.id) { i, c in
                            FilaCanal(numero: i + 1, item: c, lista: estado.lista!)
                                .onTapGesture { reproducir(canales, i) }
                                .contextMenu { menuCanal(c) }
                        }
                    }
                    .padding(.horizontal, 28).padding(.bottom, 30)
                }
            }
        }
        .sheet(item: $guiaDe) { c in GuiaCanalView(lista: estado.lista!, item: c) }
    }

    private func gruposConCanales() -> [Grupo] {
        let conCanales = Set(estado.visibles("tv").map { $0.grupoId })
        return estado.gruposVisibles("tv").filter { conCanales.contains($0.id) }
    }

    private func reproducir(_ canales: [Item], _ i: Int) {
        guard let l = estado.lista else { return }
        // Al reproducir desde un grupo se sigue con todos los canales, para cambiar de canal en orden.
        let todos = estado.visibles("tv")
        let indice = todos.firstIndex { $0.id == canales[i].id } ?? 0
        estado.reproduccion = Reproduccion(lista: l, sec: "tv", items: todos, indice: indice)
    }

    @ViewBuilder
    private func menuCanal(_ c: Item) -> some View {
        Button { guiaDe = c } label: { Label("Ver la programación", systemImage: "list.bullet.rectangle") }
        if let i = estado.esFijo(c) {
            if i > 0 { Button { estado.moverFijo(c, -1) } label: { Label("Subir un puesto", systemImage: "arrow.up") } }
            Button { estado.moverFijo(c, 1) } label: { Label("Bajar un puesto", systemImage: "arrow.down") }
            Button { estado.quitarFijo(c) } label: { Label("Quitar de los primeros", systemImage: "pin.slash") }
        } else {
            Button { estado.fijar(c) } label: { Label("Poner entre los primeros", systemImage: "pin") }
        }
        Button(role: .destructive) { estado.ocultar("tv", [c.id]) } label: { Label("Ocultar este canal", systemImage: "eye.slash") }
    }
}

struct Chip: View {
    let titulo: String
    let elegido: Bool
    let accion: () -> Void

    var body: some View {
        Button(action: accion) {
            Text(titulo).font(.system(size: 15, weight: elegido ? .semibold : .medium)).lineLimit(1)
                .foregroundColor(elegido ? Paleta.textoSeleccion : Paleta.texto)
                .padding(.horizontal, 16).padding(.vertical, 9)
                .background(Group { if elegido { Capsule().fill(Paleta.seleccion) } else { Color.clear.cristal(20) } })
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

struct Vacio: View {
    let texto: String
    var body: some View {
        Text(texto).font(.system(size: 17)).foregroundColor(Paleta.suave)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// Un canal: número, logo, nombre, programa actual con su progreso y el siguiente.
struct FilaCanal: View {
    let numero: Int
    let item: Item
    let lista: Lista
    @State private var programas: [Programa]?

    var body: some View {
        let actual = Guia.actual(programas)
        let siguiente = Guia.siguiente(programas)
        HStack(spacing: 14) {
            Text("\(numero)").font(.system(size: 15, weight: .semibold).monospacedDigit()).foregroundColor(Paleta.suave)
                .frame(width: 34, alignment: .trailing)
            LogoCanal(item: item)
            VStack(alignment: .leading, spacing: 4) {
                Text(Logos.nombre(item.nombre)).font(.system(size: 17, weight: .semibold)).foregroundColor(Paleta.texto).lineLimit(1)
                if let a = actual {
                    Text(a.titulo).font(.system(size: 14)).foregroundColor(Paleta.texto.opacity(0.85)).lineLimit(1)
                    BarraProgreso(valor: a.progreso).frame(height: 3).padding(.vertical, 2)
                    if let s = siguiente {
                        Text(Texto.hora(s.inicio) + "  " + s.titulo).font(.system(size: 12)).foregroundColor(Paleta.suave).lineLimit(1)
                    }
                } else if programas == nil && Guia.disponible(lista) {
                    Text(" ").font(.system(size: 14))
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 14).padding(.vertical, 12)
        .frame(minHeight: 96)
        .cristal(20)
        .contentShape(RoundedRectangle(cornerRadius: 20))
        .task(id: item.id) {
            if let r = Guia.rapida(lista, item) { programas = r; return }
            guard Guia.disponible(lista) else { programas = []; return }
            try? await Task.sleep(nanoseconds: 250_000_000)   // al pasar rápido no se piden las que no se paran
            if Task.isCancelled { return }
            let r = await Guia.shared.de(lista, item)
            if !Task.isCancelled { programas = r }
        }
    }
}

struct BarraProgreso: View {
    let valor: Double
    var color: Color = Paleta.texto

    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Paleta.pista.opacity(0.7))
                Capsule().fill(color).frame(width: g.size.width * CGFloat(min(max(valor, 0), 1)))
            }
        }
    }
}

/// Programación completa de un canal, con la descripción de cada programa.
struct GuiaCanalView: View {
    let lista: Lista
    let item: Item
    @Environment(\.dismiss) private var cerrar
    @State private var programas: [Programa]?

    var body: some View {
        NavigationStack {
            Group {
                if let ps = programas {
                    if ps.isEmpty {
                        Vacio(texto: "Sin información de programación")
                    } else {
                        List(ps) { p in
                            VStack(alignment: .leading, spacing: 4) {
                                HStack {
                                    Text(Texto.hora(p.inicio) + " – " + Texto.hora(p.fin)).font(.system(size: 14, weight: .semibold).monospacedDigit())
                                        .foregroundColor(p == Guia.actual(ps) ? Paleta.directo : Paleta.suave)
                                    if p == Guia.actual(ps) { Text("AHORA").font(.system(size: 11, weight: .bold)).foregroundColor(Paleta.directo) }
                                }
                                Text(p.titulo).font(.system(size: 17, weight: .semibold))
                                if !p.desc.isEmpty { Text(p.desc).font(.system(size: 14)).foregroundColor(.secondary) }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                } else {
                    ProgressView()
                }
            }
            .navigationTitle(Logos.nombre(item.nombre))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Cerrar") { cerrar() } } }
        }
        .task { programas = await Guia.shared.de(lista, item) }
    }
}
