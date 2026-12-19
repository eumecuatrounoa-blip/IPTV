import SwiftUI
import UIKit

extension UIColor {
    convenience init(hex: UInt32, alpha: CGFloat = 1) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                  blue: CGFloat(hex & 0xFF) / 255, alpha: alpha)
    }
}

extension Color {
    /// Color que cambia con el tema: claro (gris azulado) u oscuro (estilo televisión).
    static func tema(_ claro: UInt32, _ oscuro: UInt32, _ aClaro: CGFloat = 1, _ aOscuro: CGFloat = 1) -> Color {
        Color(UIColor { t in t.userInterfaceStyle == .dark ? UIColor(hex: oscuro, alpha: aOscuro) : UIColor(hex: claro, alpha: aClaro) })
    }
    init(hex: UInt32, opacity: Double = 1) { self.init(UIColor(hex: hex, alpha: opacity)) }
}

/// Paleta de la app (la misma que la versión Android).
enum Paleta {
    static let fondo = Color.tema(0xD3DCE8, 0x0E0E10)
    static let fondoArriba = Color.tema(0xE2E9F3, 0x232327)
    static let fondoAbajo = Color.tema(0xBEC9D9, 0x000000)
    static let superficie = Color.tema(0xE6ECF4, 0x1C1C1E)
    static let superficie2 = Color.tema(0xCCD5E2, 0x2C2C2E)
    static let foco = Color.tema(0xBAC5D5, 0x3A3A3C)
    static let texto = Color.tema(0x101828, 0xFFFFFF)
    static let suave = Color.tema(0x546074, 0x8E8E93)
    static let acento = Color.tema(0x007AFF, 0x0A84FF)
    static let directo = Color.tema(0xFF3B30, 0xFF453A)
    static let pista = Color.tema(0xAEB9C9, 0x48484A)
    /// Píldora del elemento elegido en el menú lateral: blanca en oscuro, azul en claro.
    static let seleccion = Color.tema(0xFFFFFF, 0xFFFFFF, 0.95, 1)
    static let textoSeleccion = Color.tema(0x101828, 0x000000)
}

/// Fondo general: degradado vertical.
struct FondoApp: View {
    var body: some View {
        LinearGradient(colors: [Paleta.fondoArriba, Paleta.fondo, Paleta.fondoAbajo], startPoint: .top, endPoint: .bottom)
            .ignoresSafeArea()
    }
}

/// Cristal: desenfoque del sistema + capa tintada algo más clara arriba, reflejo y filo claro.
struct Cristal: ViewModifier {
    var radio: CGFloat = 22
    @Environment(\.colorScheme) private var esquema

    func body(content: Content) -> some View {
        let forma = RoundedRectangle(cornerRadius: radio, style: .continuous)
        let oscuro = esquema == .dark
        return content
            .background(
                ZStack {
                    forma.fill(.ultraThinMaterial)
                    forma.fill(LinearGradient(
                        colors: oscuro ? [Color(hex: 0x3A3C44, opacity: 0.75), Color(hex: 0x16171C, opacity: 0.85)]
                                       : [Color(hex: 0xF4F7FC, opacity: 0.78), Color(hex: 0xC4CFE0, opacity: 0.86)],
                        startPoint: .top, endPoint: .bottom))
                    forma.fill(LinearGradient(
                        colors: [Color.white.opacity(oscuro ? 0.10 : 0.35), Color.white.opacity(oscuro ? 0.02 : 0.06), .clear],
                        startPoint: .top, endPoint: .bottom))
                    forma.strokeBorder(Color.white.opacity(oscuro ? 0.18 : 0.5), lineWidth: 1)
                }
            )
            .clipShape(forma)
    }
}

extension View {
    func cristal(_ radio: CGFloat = 22) -> some View { modifier(Cristal(radio: radio)) }
}

/// Botón en cápsula de cristal.
struct BotonCristal: View {
    let titulo: String
    var icono: String? = nil
    var principal = false
    let accion: () -> Void

    var body: some View {
        Button(action: accion) {
            HStack(spacing: 8) {
                if let icono { Image(systemName: icono).font(.system(size: 15, weight: .semibold)) }
                Text(titulo).font(.system(size: 16, weight: .semibold))
            }
            .padding(.horizontal, 18).padding(.vertical, 11)
            .foregroundColor(principal ? .black : Paleta.texto)
            .background(principal ? AnyView(Capsule().fill(Color.white)) : AnyView(Color.clear.cristal(22)))
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// Elegir tema: oscuro (por defecto), claro o según el sistema.
enum Tema {
    static let opciones = [("oscuro", "Oscuro"), ("claro", "Claro"), ("sistema", "Según el sistema")]
    static func esquema(_ clave: String) -> ColorScheme? {
        switch clave { case "claro": return .light; case "sistema": return nil; default: return .dark }
    }
    static func nombre(_ clave: String) -> String { opciones.first { $0.0 == clave }?.1 ?? "Oscuro" }
}
