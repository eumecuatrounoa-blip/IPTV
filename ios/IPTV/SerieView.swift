import SwiftUI

/// Ficha de una serie: cabecera con carátula, «Ver» o «Reanudar», temporadas y episodios.
struct SerieView: View {
    let serie: Item
    let reanudar: Bool
    @EnvironmentObject var estado: Estado
    @Environment(\.dismiss) private var cerrar
    @State private var ficha: FichaSerie?
    @State private var error: String?
    @State private var temporada = ""
    @State private var puntos: [String: [Double]] = [:]
    @State private var yaReanudada = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                cabecera
                if let f = ficha {
                    if f.temporadas.count > 1 {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 10) {
                                ForEach(f.temporadas) { t in
                                    Chip(titulo: "Temporada \(t.numero)", elegido: temporada == t.numero) { temporada = t.numero }
                                }
                            }
                            .padding(.horizontal, 28)
                        }
                    }
                    let eps = f.temporadas.first { $0.numero == temporada }?.episodios ?? []
                    LazyVStack(spacing: 12) {
                        ForEach(eps) { e in
                            FilaEpisodio(episodio: e, punto: puntos[e.id]).onTapGesture { reproducir(e) }
                        }
                    }
                    .padding(.horizontal, 28)
                } else if let error {
                    Text(error).foregroundColor(Paleta.suave).padding(28)
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(40)
                }
            }
            .padding(.bottom, 30)
        }
        .background(FondoApp())
        .navigationBarHidden(true)
        .task { await cargar() }
        .onChange(of: estado.reproduccion == nil) { cerrado in
            if cerrado, let l = estado.lista { puntos = Historial.episodios(l.id, serie.id) }
        }
    }

    private var cabecera: some View {
        let fondo = ficha?.fondo ?? ""
        let portada = (ficha?.portada.isEmpty == false ? ficha!.portada : serie.logo)
        let visto = estado.lista.flatMap { Historial.de($0.id, "series", serie.id) }
        return ZStack(alignment: .bottomLeading) {
            Paleta.superficie2
            if !fondo.isEmpty { Imagen(url: fondo, maximo: 1600) }
            else if portada.hasPrefix("http") { Imagen(url: portada, maximo: 600).blur(radius: 30).overlay(Color.black.opacity(0.3)) }
            LinearGradient(colors: [.clear, .black.opacity(0.9)], startPoint: .top, endPoint: .bottom)
            HStack(alignment: .bottom, spacing: 24) {
                if portada.hasPrefix("http") {
                    Imagen(url: portada, maximo: 600).frame(width: 170, height: 250)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .shadow(color: .black.opacity(0.4), radius: 12, y: 6)
                }
                VStack(alignment: .leading, spacing: 10) {
                    Text(Logos.titulo(serie.nombre)).font(.system(size: 38, weight: .bold)).foregroundColor(.white).lineLimit(2)
                    if let d = ficha?.datos, !d.isEmpty { Text(d).font(.system(size: 15, weight: .medium)).foregroundColor(.white.opacity(0.85)) }
                    if let s = ficha?.sinopsis, !s.isEmpty {
                        Text(s).font(.system(size: 15)).foregroundColor(.white.opacity(0.85)).lineLimit(4)
                    }
                    HStack(spacing: 12) {
                        if let v = visto, !v.episodio.isEmpty, let e = buscar(v.episodio) {
                            BotonCristal(titulo: "Reanudar · " + "T\(e.grupoId) E\(e.num)", icono: "play.fill", principal: true) { reproducir(e) }
                        } else if let e = ficha?.temporadas.first?.episodios.first {
                            BotonCristal(titulo: "Ver", icono: "play.fill", principal: true) { reproducir(e) }
                        }
                    }
                    .padding(.top, 4)
                }
                Spacer(minLength: 0)
            }
            .padding(28)
            Button { cerrar() } label: {
                Image(systemName: "chevron.left").font(.system(size: 18, weight: .bold)).foregroundColor(.white)
                    .frame(width: 44, height: 44).cristal(22)
            }
            .buttonStyle(.plain)
            .padding(20)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
        .frame(height: 440)
        .clipped()
    }

    private func buscar(_ id: String) -> Item? {
        ficha?.temporadas.lazy.flatMap { $0.episodios }.first { $0.id == id }
    }

    private func cargar() async {
        guard let l = estado.lista, ficha == nil else { return }
        puntos = Historial.episodios(l.id, serie.id)
        do {
            let f = try await Fuente.serie(l, serie.id)
            ficha = f
            let visto = Historial.de(l.id, "series", serie.id)
            if let v = visto, let e = buscar(v.episodio) { temporada = e.grupoId } else { temporada = f.temporadas.first?.numero ?? "" }
            if reanudar, !yaReanudada, let v = visto, let e = buscar(v.episodio) {
                yaReanudada = true
                reproducir(e)
            }
            if f.temporadas.isEmpty { error = "Esta serie no tiene episodios" }
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func reproducir(_ e: Item) {
        guard let l = estado.lista, let f = ficha else { return }
        // Todos los episodios seguidos: al acabar uno empieza el siguiente, también de la temporada siguiente.
        let todos = f.temporadas.flatMap { $0.episodios }
        let i = todos.firstIndex { $0.id == e.id } ?? 0
        estado.reproduccion = Reproduccion(lista: l, sec: "episodio", items: todos, indice: i, serieId: serie.id,
                                           serieNombre: Logos.titulo(serie.nombre), seriePortada: f.portada.isEmpty ? serie.logo : f.portada)
    }
}

struct FilaEpisodio: View {
    let episodio: Item
    let punto: [Double]?

    var body: some View {
        let pos = punto?.first ?? 0, dur = punto?.last ?? 0
        let terminado = Historial.terminado(pos, dur) || (pos == 1 && dur == 1)
        HStack(alignment: .top, spacing: 16) {
            ZStack(alignment: .bottom) {
                Paleta.superficie2
                if episodio.logo.hasPrefix("http") { Imagen(url: episodio.logo, maximo: 500) }
                else { Image(systemName: "play.rectangle").font(.system(size: 30)).foregroundColor(Paleta.suave) }
                if dur > 0, !terminado, pos > 0 {
                    BarraProgreso(valor: pos / dur, color: Paleta.directo).frame(height: 3).padding(.horizontal, 8).padding(.bottom, 6)
                }
            }
            .frame(width: 220, height: 124)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Text("\(episodio.num). \(episodio.titulo)").font(.system(size: 17, weight: .semibold)).foregroundColor(Paleta.texto).lineLimit(2)
                    if terminado { Image(systemName: "checkmark.circle.fill").foregroundColor(Paleta.acento) }
                }
                if !episodio.dur.isEmpty { Text(episodio.dur).font(.system(size: 13)).foregroundColor(Paleta.suave) }
                if !episodio.desc.isEmpty { Text(episodio.desc).font(.system(size: 14)).foregroundColor(Paleta.suave).lineLimit(3) }
            }
            Spacer(minLength: 0)
        }
        .padding(12)
        .cristal(18)
        .contentShape(RoundedRectangle(cornerRadius: 18))
    }
}
