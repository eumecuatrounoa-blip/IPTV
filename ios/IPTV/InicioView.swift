import SwiftUI

/// Pantalla principal de una lista: menú lateral flotante de cristal y su contenido.
struct InicioView: View {
    @EnvironmentObject var estado: Estado
    @State private var seccion = "directo"

    struct Opcion: Identifiable { let id: String; let titulo: String; let icono: String
        init(_ a: String, _ b: String, _ c: String) { id = a; titulo = b; icono = c }
    }

    private var opciones: [Opcion] {
        var o = [Opcion("directo", "Directo", "tv")]
        if estado.lista?.esXtream == true {
            o.append(Opcion("pelis", "Películas", "film"))
            o.append(Opcion("series", "Series", "play.rectangle.on.rectangle"))
        }
        o.append(Opcion("buscar", "Buscar", "magnifyingglass"))
        o.append(Opcion("ajustes", "Ajustes", "gearshape"))
        return o
    }

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            lateral
                .padding(.leading, 18).padding(.vertical, 18)
            ZStack {
                switch seccion {
                case "pelis": VodView(sec: "pelis").id("pelis")
                case "series": VodView(sec: "series").id("series")
                case "buscar": NavigationStack { BuscarView() }
                case "ajustes": NavigationStack { AjustesView() }
                default: DirectoView()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .task { await estado.automatico() }
    }

    private var lateral: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(estado.lista?.nombre ?? "")
                .font(.system(size: 13, weight: .semibold)).foregroundColor(Paleta.suave)
                .textCase(.uppercase).lineLimit(1)
                .padding(.horizontal, 14).padding(.top, 8).padding(.bottom, 12)
            ForEach(opciones) { o in
                let elegido = seccion == o.id
                Button {
                    withAnimation(.easeInOut(duration: 0.18)) { seccion = o.id }
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: o.icono).font(.system(size: 19, weight: .semibold)).frame(width: 26)
                        Text(o.titulo).font(.system(size: 17, weight: elegido ? .semibold : .regular))
                        Spacer(minLength: 0)
                    }
                    .foregroundColor(elegido ? Paleta.textoSeleccion : Paleta.texto)
                    .padding(.horizontal, 14).frame(height: 48)
                    .background(Capsule().fill(elegido ? Paleta.seleccion : Color.clear))
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
            }
            Spacer()
        }
        .padding(10)
        .frame(width: 230)
        .frame(maxHeight: .infinity)
        .cristal(26)
    }
}

/// Título grande de cada sección.
struct Cabecera: View {
    let titulo: String
    var subtitulo: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(titulo).font(.system(size: 34, weight: .bold)).foregroundColor(Paleta.texto)
            if let subtitulo { Text(subtitulo).font(.system(size: 15)).foregroundColor(Paleta.suave) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Recuadro del logo del canal sobre cristal; sin logo, la inicial.
struct LogoCanal: View {
    let item: Item
    var ancho: CGFloat = 92
    var alto: CGFloat = 56

    var body: some View {
        let url = Logos.de(item)
        ZStack {
            if url.hasPrefix("http") {
                Imagen(url: url, modo: .fit, maximo: 300).padding(8)
            } else {
                Text(String(Logos.nombre(item.nombre).prefix(1)).uppercased())
                    .font(.system(size: alto * 0.42, weight: .bold)).foregroundColor(Paleta.texto)
            }
        }
        .frame(width: ancho, height: alto)
        .cristal(12)
    }
}
