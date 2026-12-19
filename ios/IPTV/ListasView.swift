import SwiftUI

/// Gestionar listas: las guardadas, añadir, editar, actualizar y eliminar.
struct ListasView: View {
    @EnvironmentObject var estado: Estado
    @State private var editando: Lista?
    @State private var borrar: Lista?

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Reproductor IPTV").font(.system(size: 38, weight: .bold)).foregroundColor(Paleta.texto)
                    Text(estado.listas.isEmpty ? "Añade tu primera lista para empezar" : "Elige una lista")
                        .font(.system(size: 17)).foregroundColor(Paleta.suave)
                }
                Spacer()
                if estado.lista != nil && estado.gestionarListas {
                    BotonCristal(titulo: "Volver", icono: "chevron.left") { estado.gestionarListas = false }
                }
                BotonCristal(titulo: "Añadir lista", icono: "plus", principal: true) {
                    editando = Lista(id: UUID().uuidString, nombre: "")
                }
            }
            ScrollView {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 320), spacing: 18)], spacing: 18) {
                    ForEach(estado.listas) { l in tarjeta(l) }
                }
                .padding(.bottom, 40)
            }
        }
        .padding(.horizontal, 40).padding(.top, 30)
        .sheet(item: $editando) { l in
            FormularioLista(lista: l, nueva: !estado.listas.contains { $0.id == l.id })
                .environmentObject(estado)
        }
        .alert("¿Eliminar la lista?", isPresented: Binding(get: { borrar != nil }, set: { if !$0 { borrar = nil } })) {
            Button("Eliminar", role: .destructive) { if let b = borrar { estado.borrarLista(b) }; borrar = nil }
            Button("Cancelar", role: .cancel) { borrar = nil }
        } message: { Text("Se borrarán también lo oculto, el orden y el historial de «\(borrar?.nombre ?? "")».") }
    }

    private func tarjeta(_ l: Lista) -> some View {
        let actual = estado.lista?.id == l.id
        return Button {
            estado.gestionarListas = false
            Task { await estado.abrir(l) }
        } label: {
            HStack(spacing: 16) {
                Image(systemName: l.esXtream ? "server.rack" : "list.bullet.rectangle")
                    .font(.system(size: 24, weight: .semibold)).foregroundColor(Paleta.texto)
                    .frame(width: 54, height: 54).cristal(14)
                VStack(alignment: .leading, spacing: 4) {
                    Text(l.nombre.isEmpty ? "Sin nombre" : l.nombre).font(.system(size: 19, weight: .semibold)).foregroundColor(Paleta.texto)
                    Text(l.esXtream ? "Xtream · \(l.usuario)" : "M3U").font(.system(size: 14)).foregroundColor(Paleta.suave).lineLimit(1)
                    if let c = Fuente.textoCaducidad(Almacen.caducidad(l.id)) {
                        Text(c.0).font(.system(size: 13, weight: c.1 ? .semibold : .regular)).foregroundColor(c.1 ? Paleta.directo : Paleta.suave)
                    }
                }
                Spacer()
                if actual { Image(systemName: "checkmark.circle.fill").foregroundColor(Paleta.acento).font(.system(size: 22)) }
                Menu {
                    Button { editando = l } label: { Label("Editar datos", systemImage: "pencil") }
                    Button { Task { await estado.abrir(l); await estado.actualizar(l, optimizar: true) } } label: {
                        Label("Actualizar", systemImage: "arrow.clockwise")
                    }
                    Button(role: .destructive) { borrar = l } label: { Label("Eliminar", systemImage: "trash") }
                } label: {
                    Image(systemName: "ellipsis").font(.system(size: 20, weight: .semibold)).foregroundColor(Paleta.texto)
                        .frame(width: 44, height: 44)
                }
            }
            .padding(18)
            .cristal(22)
        }
        .buttonStyle(.plain)
    }
}

/// Añadir o editar una lista.
struct FormularioLista: View {
    @EnvironmentObject var estado: Estado
    @Environment(\.dismiss) private var cerrar
    @State var lista: Lista
    let nueva: Bool
    @State private var agenteOtro = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Tipo", selection: $lista.tipo) {
                        Text("Xtream (usuario y contraseña)").tag("xtream")
                        Text("Lista M3U (enlace)").tag("m3u")
                    }
                    .pickerStyle(.segmented)
                    TextField("Nombre (p. ej. Mi lista)", text: $lista.nombre)
                }
                if lista.esXtream {
                    Section("Cuenta Xtream") {
                        TextField("Servidor (http://servidor:puerto)", text: $lista.servidor)
                            .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        TextField("Usuario", text: $lista.usuario).textInputAutocapitalization(.never).autocorrectionDisabled()
                        SecureField("Contraseña", text: $lista.clave)
                        Picker("Formato de los canales", selection: $lista.formato) {
                            Text("TS (recomendado)").tag("ts")
                            Text("M3U8 (HLS)").tag("m3u8")
                        }
                    }
                } else {
                    Section("Lista M3U") {
                        TextField("Enlace de la lista (http…)", text: $lista.url)
                            .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        TextField("Guía EPG (XMLTV, opcional)", text: $lista.epg)
                            .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    }
                }
                Section {
                    Picker("Identificarse como", selection: Binding(
                        get: { agenteOtro ? "*" : lista.agente },
                        set: { v in if v == "*" { agenteOtro = true } else { agenteOtro = false; lista.agente = v } })) {
                        ForEach(0..<Fuente.agentes.count, id: \.self) { i in Text(Fuente.agentes[i].0).tag(Fuente.agentes[i].1) }
                        Text("Otro (escríbelo abajo)").tag("*")
                    }
                    if agenteOtro {
                        TextField("User-Agent", text: $lista.agente).textInputAutocapitalization(.never).autocorrectionDisabled()
                    }
                } footer: {
                    Text("Si el servidor deniega el acceso (error 403), prueba otra opción.")
                }
            }
            .navigationTitle(nueva ? "Añadir lista" : "Editar lista")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { cerrar() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar") { guardar() }.disabled(!valida)
                }
            }
            .onAppear { agenteOtro = !lista.agente.isEmpty && !Fuente.agentes.contains { $0.1 == lista.agente } }
        }
    }

    private var valida: Bool {
        lista.esXtream ? !lista.servidor.trimmingCharacters(in: .whitespaces).isEmpty && !lista.usuario.isEmpty && !lista.clave.isEmpty
                       : lista.url.lowercased().hasPrefix("http")
    }

    private func guardar() {
        var l = lista
        if l.nombre.trimmingCharacters(in: .whitespaces).isEmpty {
            l.nombre = l.esXtream ? (URL(string: Fuente.base(l))?.host ?? "Mi lista") : "Lista M3U"
        }
        let anterior = estado.listas.first { $0.id == l.id }
        estado.guardarLista(l)
        cerrar()
        let cambiaOrigen = anterior == nil || anterior?.servidor != l.servidor || anterior?.usuario != l.usuario ||
            anterior?.clave != l.clave || anterior?.url != l.url || anterior?.tipo != l.tipo
        Task {
            if cambiaOrigen { Cache.borrar(l.id) }
            estado.gestionarListas = false
            await estado.abrir(l)
        }
    }
}
