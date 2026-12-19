import SwiftUI

/// Buscador sin importar tildes ni mayúsculas, en canales, películas y series.
struct BuscarView: View {
    @EnvironmentObject var estado: Estado
    @State private var texto = ""
    struct Resultado: Identifiable { let id: String; let items: [Item] }
    @State private var resultados: [Resultado] = []
    @State private var camino = NavigationPath()
    @FocusState private var foco: Bool

    var body: some View {
        NavigationStack(path: $camino) {
            VStack(alignment: .leading, spacing: 16) {
                Cabecera(titulo: "Buscar").padding(.horizontal, 28).padding(.top, 22)
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass").foregroundColor(Paleta.suave)
                    TextField("Canales, películas o series", text: $texto)
                        .font(.system(size: 18)).foregroundColor(Paleta.texto)
                        .autocorrectionDisabled().textInputAutocapitalization(.never).focused($foco)
                    if !texto.isEmpty {
                        Button { texto = "" } label: { Image(systemName: "xmark.circle.fill").foregroundColor(Paleta.suave) }
                    }
                }
                .padding(.horizontal, 18).padding(.vertical, 14)
                .cristal(18)
                .padding(.horizontal, 28)
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        ForEach(resultados) { r in
                            Text(Secciones.titulo(r.id) + " · \(r.items.count)").font(.system(size: 22, weight: .bold)).foregroundColor(Paleta.texto)
                                .padding(.horizontal, 28)
                            if r.id == "tv" {
                                LazyVGrid(columns: [GridItem(.adaptive(minimum: 440), spacing: 14)], spacing: 14) {
                                    ForEach(r.items.prefix(60)) { c in
                                        FilaCanal(numero: numeroDe(c), item: c, lista: estado.lista!).onTapGesture { reproducirCanal(c) }
                                    }
                                }
                                .padding(.horizontal, 28)
                            } else {
                                ScrollView(.horizontal, showsIndicators: false) {
                                    LazyHStack(spacing: 18) {
                                        ForEach(r.items.prefix(80)) { it in
                                            Tarjeta(item: it, sec: r.id).onTapGesture { abrir(it, r.id) }
                                        }
                                    }
                                    .padding(.horizontal, 28)
                                }
                            }
                        }
                        if !texto.isEmpty && resultados.isEmpty {
                            Vacio(texto: "Sin resultados").frame(height: 200)
                        }
                    }
                    .padding(.bottom, 30)
                }
            }
            .navigationBarHidden(true)
            .navigationDestination(for: SerieElegida.self) { s in SerieView(serie: s.item, reanudar: false) }
        }
        .task(id: texto) {
            try? await Task.sleep(nanoseconds: 300_000_000)
            if Task.isCancelled { return }
            buscar()
        }
        .onAppear { if texto.isEmpty { foco = true } }
    }

    private func buscar() {
        let q = Texto.normalizar(texto)
        guard q.count >= 2, let l = estado.lista else { resultados = []; return }
        var r: [Resultado] = []
        for sec in l.secciones {
            let nombres = estado.nombresNormalizados(sec)
            let encontrados = estado.visibles(sec).filter { nombres[$0.id]?.contains(q) == true }
            if !encontrados.isEmpty { r.append(Resultado(id: sec, items: encontrados)) }
        }
        resultados = r
    }

    private func numeroDe(_ c: Item) -> Int { (estado.visibles("tv").firstIndex { $0.id == c.id } ?? 0) + 1 }

    private func reproducirCanal(_ c: Item) {
        guard let l = estado.lista else { return }
        let todos = estado.visibles("tv")
        estado.reproduccion = Reproduccion(lista: l, sec: "tv", items: todos, indice: todos.firstIndex { $0.id == c.id } ?? 0)
    }

    private func abrir(_ it: Item, _ sec: String) {
        guard let l = estado.lista else { return }
        if sec == "series" { camino.append(SerieElegida(item: it, reanudar: false)) }
        else { estado.reproduccion = Reproduccion(lista: l, sec: "pelis", items: [it], indice: 0) }
    }
}
