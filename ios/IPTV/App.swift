import SwiftUI

@main
struct ReproductorIPTVApp: App {
    @StateObject private var estado = Estado()
    @AppStorage("tema") private var tema = "oscuro"
    @Environment(\.scenePhase) private var fase

    var body: some Scene {
        WindowGroup {
            Raiz()
                .environmentObject(estado)
                .preferredColorScheme(Tema.esquema(tema))
                .onChange(of: fase) { f in
                    if f == .active { Task { await estado.automatico() } }
                }
        }
    }
}

struct Raiz: View {
    @EnvironmentObject var estado: Estado

    var body: some View {
        ZStack {
            FondoApp()
            if estado.lista == nil || estado.gestionarListas {
                ListasView()
            } else {
                InicioView()
            }
            if let c = estado.cargando { Progreso(texto: c) }
            if let p = estado.comprobando {
                Progreso(texto: "Comprobando \(p.hechos) de \(p.total)…  (no responden: \(p.fallan))",
                         fraccion: Double(p.hechos) / Double(max(p.total, 1)),
                         cancelar: { estado.cancelarComprobar() })
            }
        }
        .fullScreenCover(item: $estado.reproduccion) { r in
            ReproductorView(r: r).environmentObject(estado)
        }
        .alert(estado.aviso?.titulo ?? "", isPresented: Binding(get: { estado.aviso != nil }, set: { if !$0 { estado.aviso = nil } })) {
            Button("Aceptar", role: .cancel) { estado.aviso = nil }
        } message: {
            Text(estado.aviso?.texto ?? "")
        }
        .alert("No responden \(estado.noResponden?.count ?? 0) canales",
               isPresented: Binding(get: { estado.noResponden != nil }, set: { if !$0 { estado.noResponden = nil } })) {
            Button("Ocultarlos", role: .destructive) {
                estado.ocultar("tv", (estado.noResponden ?? []).map { $0.id })
                estado.noResponden = nil
            }
            Button("Dejarlos", role: .cancel) { estado.noResponden = nil }
        } message: {
            let n = estado.noResponden ?? []
            Text(n.prefix(30).map { "• " + $0.nombre }.joined(separator: "\n") + (n.count > 30 ? "\n… y \(n.count - 30) más" : "") +
                 "\n\nPuede ser una caída momentánea. Si los ocultas, puedes volver a mostrarlos en Ajustes.")
        }
    }
}

/// Aviso de progreso sobre la pantalla.
struct Progreso: View {
    let texto: String
    var fraccion: Double? = nil
    var cancelar: (() -> Void)? = nil

    var body: some View {
        ZStack {
            Color.black.opacity(0.35).ignoresSafeArea()
            VStack(spacing: 16) {
                if let fraccion {
                    ProgressView(value: fraccion).tint(Paleta.acento).frame(width: 300)
                } else {
                    ProgressView().controlSize(.large)
                }
                Text(texto).font(.system(size: 16, weight: .medium)).foregroundColor(Paleta.texto)
                    .multilineTextAlignment(.center).frame(maxWidth: 360)
                if let cancelar { BotonCristal(titulo: "Cancelar", accion: cancelar) }
            }
            .padding(28)
            .cristal(24)
        }
        .transition(.opacity)
    }
}
