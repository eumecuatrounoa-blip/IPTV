import SwiftUI

/// Ajustes: lista, canales, idioma y apariencia.
struct AjustesView: View {
    @EnvironmentObject var estado: Estado
    @AppStorage("tema") private var tema = "oscuro"
    @State private var confirmarIdioma = false
    @State private var propuesta: [(String, [Grupo], [Item])] = []
    @State private var caducidad: Double?

    var body: some View {
        let _ = estado.version
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                Cabecera(titulo: "Ajustes").padding(.top, 22)
                if let l = estado.lista {
                    bloque("Lista") {
                        Fila(icono: "list.bullet", titulo: l.nombre, detalle: Fuente.textoCaducidad(caducidad)?.0 ?? (l.esXtream ? "Xtream" : "M3U"),
                             alerta: Fuente.textoCaducidad(caducidad)?.1 ?? false) { estado.gestionarListas = true }
                        Fila(icono: "rectangle.stack", titulo: "Gestionar listas", detalle: "Añadir, editar, cambiar o eliminar") { estado.gestionarListas = true }
                        Fila(icono: "arrow.clockwise", titulo: "Actualizar lista", detalle: ultima(l)) {
                            Task { await estado.actualizar(l, optimizar: true) }
                        }
                        Menu {
                            ForEach([12, 24, 168], id: \.self) { h in
                                Button { Almacen.ponerHorasAuto(l.id, h); estado.refrescar() } label: {
                                    if Almacen.horasAuto(l.id) == h { Label(textoHoras(h), systemImage: "checkmark") } else { Text(textoHoras(h)) }
                                }
                            }
                        } label: {
                            FilaContenido(icono: "clock", titulo: "Actualización automática", detalle: textoHoras(Almacen.horasAuto(l.id)))
                        }
                    }
                    bloque("Canales") {
                        Fila(icono: "wand.and.stars", titulo: "Ordenar y optimizar canales",
                             detalle: "Orden de Movistar Plus+ y la versión más estable de cada canal") {
                            Task { await estado.elegirEstables(l) }
                        }
                        NavigationLink { OcultarView() } label: {
                            FilaContenido(icono: "eye", titulo: "Canales y grupos visibles", detalle: "Ocultar o mostrar grupos, canales, películas y series", flecha: true)
                        }
                        .buttonStyle(.plain)
                        Fila(icono: "checkmark.shield", titulo: "Comprobar qué canales funcionan", detalle: "Y ocultar los que no responden") {
                            Task { await estado.comprobarTodos() }
                        }
                        Fila(icono: "character.bubble", titulo: "Ocultar lo que no está en castellano", detalle: "Grupos y contenidos en EN, FR, latino, VOSE…") {
                            propuesta = estado.propuestaIdioma()
                            if propuesta.allSatisfy({ $0.1.isEmpty && $0.2.isEmpty }) {
                                estado.aviso = ("Idioma", "No he encontrado grupos ni contenidos marcados en otro idioma.")
                            } else { confirmarIdioma = true }
                        }
                    }
                }
                bloque("Apariencia") {
                    Menu {
                        ForEach(0..<Tema.opciones.count, id: \.self) { i in
                            let o = Tema.opciones[i]
                            Button { tema = o.0 } label: { if tema == o.0 { Label(o.1, systemImage: "checkmark") } else { Text(o.1) } }
                        }
                    } label: {
                        FilaContenido(icono: "circle.lefthalf.filled", titulo: "Tema", detalle: Tema.nombre(tema))
                    }
                }
                bloque("Acerca de") {
                    FilaContenido(icono: "info.circle", titulo: "Reproductor IPTV para iPad",
                                  detalle: "Versión " + (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0") + " · reproducción con VLC")
                }
            }
            .padding(.horizontal, 28).padding(.bottom, 40)
            .frame(maxWidth: 860, alignment: .leading)
        }
        .navigationBarHidden(true)
        .task {
            guard let l = estado.lista else { return }
            caducidad = Almacen.caducidad(l.id)
            if let c = await Fuente.caducidad(l) { caducidad = c }
        }
        .alert("¿Ocultar lo que no está en castellano?", isPresented: $confirmarIdioma) {
            Button("Ocultar", role: .destructive) {
                for p in propuesta {
                    if !p.1.isEmpty { estado.ocultar(p.0, p.1.map { $0.id }, grupos: true) }
                    if !p.2.isEmpty { estado.ocultar(p.0, p.2.map { $0.id }) }
                }
            }
            Button("Cancelar", role: .cancel) {}
        } message: {
            Text(mensajeIdioma())
        }
    }

    private func mensajeIdioma() -> String {
        var partes: [String] = []
        for p in propuesta where !p.1.isEmpty || !p.2.isEmpty {
            var t = Secciones.titulo(p.0) + ": \(p.1.count) grupos y \(p.2.count) elementos sueltos"
            if !p.1.isEmpty {
                let ejemplos = p.1.prefix(6).map { $0.nombre }.joined(separator: ", ")
                t += "\n(" + ejemplos + (p.1.count > 6 ? "…)" : ")")
            }
            partes.append(t)
        }
        return partes.joined(separator: "\n\n") + "\n\nSe ocultan también los marcados como latino, VOSE o subtitulados. Puedes volver a mostrarlo en Canales y grupos visibles."
    }

    private func ultima(_ l: Lista) -> String {
        guard let d = Almacen.actualizada(l.id) else { return "Descargar de nuevo y ordenar los canales" }
        let min = Int(Date().timeIntervalSince(d) / 60)
        let t: String
        if min < 2 { t = "ahora mismo" } else if min < 60 { t = "hace \(min) min" } else if min < 48 * 60 { t = "hace \(min / 60) h" } else { t = "hace \(min / 1440) días" }
        return "Última actualización: " + t
    }

    private func textoHoras(_ h: Int) -> String { h == 12 ? "Cada 12 horas" : h == 168 ? "Una vez a la semana" : "Cada 24 horas" }

    private func bloque<C: View>(_ titulo: String, @ViewBuilder _ contenido: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(titulo.uppercased()).font(.system(size: 13, weight: .semibold)).foregroundColor(Paleta.suave).padding(.leading, 6)
            VStack(spacing: 0) { contenido() }
                .padding(.vertical, 6)
                .cristal(22)
        }
    }
}

struct FilaContenido: View {
    let icono: String
    let titulo: String
    var detalle: String? = nil
    var alerta = false
    var flecha = false

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: icono).font(.system(size: 18, weight: .semibold)).foregroundColor(Paleta.texto).frame(width: 34, height: 34)
            VStack(alignment: .leading, spacing: 2) {
                Text(titulo).font(.system(size: 17, weight: .medium)).foregroundColor(Paleta.texto)
                if let detalle { Text(detalle).font(.system(size: 14)).foregroundColor(alerta ? Paleta.directo : Paleta.suave).lineLimit(2) }
            }
            Spacer(minLength: 0)
            if flecha { Image(systemName: "chevron.right").foregroundColor(Paleta.suave) }
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .contentShape(Rectangle())
    }
}

struct Fila: View {
    let icono: String
    let titulo: String
    var detalle: String? = nil
    var alerta = false
    let accion: () -> Void

    var body: some View {
        Button(action: accion) { FilaContenido(icono: icono, titulo: titulo, detalle: detalle, alerta: alerta) }
            .buttonStyle(.plain)
    }
}

/// Ocultar o mostrar grupos y elementos de cada sección.
struct OcultarView: View {
    @EnvironmentObject var estado: Estado
    @State private var sec = "tv"

    var body: some View {
        let _ = estado.version
        let l = estado.lista
        let og = l.map { Almacen.ocultos($0.id, sec, "g") } ?? []
        let cuenta = Dictionary(grouping: estado.items(sec), by: { $0.grupoId }).mapValues { $0.count }
        List {
            Section {
                Picker("Sección", selection: $sec) {
                    ForEach(l?.secciones ?? ["tv"], id: \.self) { s in Text(Secciones.titulo(s)).tag(s) }
                }
                .pickerStyle(.segmented)
                HStack {
                    Button("Mostrar todos") { estado.ocultar(sec, estado.grupos(sec).map { $0.id }, grupos: true, ocultar: false) }
                    Spacer()
                    Button("Ocultar todos") { estado.ocultar(sec, estado.grupos(sec).map { $0.id }, grupos: true) }
                }
                .buttonStyle(.borderless)
            } footer: { Text("Toca un grupo para ver y ocultar sus elementos uno a uno.") }
            Section("Grupos") {
                ForEach(estado.grupos(sec)) { g in
                    HStack {
                        NavigationLink { OcultarGrupoView(sec: sec, grupo: g) } label: {
                            VStack(alignment: .leading) {
                                Text(g.nombre)
                                Text(Secciones.unidades(sec, cuenta[g.id] ?? 0)).font(.caption).foregroundColor(.secondary)
                            }
                        }
                        Toggle("", isOn: Binding(get: { !og.contains(g.id) },
                                                 set: { v in estado.ocultar(sec, [g.id], grupos: true, ocultar: !v) }))
                            .labelsHidden()
                    }
                }
            }
        }
        .navigationTitle("Canales y grupos visibles")
        .navigationBarHidden(false)
    }
}

struct OcultarGrupoView: View {
    let sec: String
    let grupo: Grupo
    @EnvironmentObject var estado: Estado

    var body: some View {
        let _ = estado.version
        let oc = estado.lista.map { Almacen.ocultos($0.id, sec, "c") } ?? []
        let items = estado.items(sec).filter { $0.grupoId == grupo.id }
        List {
            Section {
                HStack {
                    Button("Mostrar todos") { estado.ocultar(sec, items.map { $0.id }, ocultar: false) }
                    Spacer()
                    Button("Ocultar todos") { estado.ocultar(sec, items.map { $0.id }) }
                }
                .buttonStyle(.borderless)
            }
            Section(Secciones.unidades(sec, items.count)) {
                ForEach(items) { it in
                    Toggle(sec == "tv" ? it.nombre : Logos.titulo(it.nombre),
                           isOn: Binding(get: { !oc.contains(it.id) }, set: { v in estado.ocultar(sec, [it.id], ocultar: !v) }))
                }
            }
        }
        .navigationTitle(grupo.nombre)
    }
}
