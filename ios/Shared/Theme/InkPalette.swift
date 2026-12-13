import SwiftUI

/// The tones of the lettering, after the chant (user: "adjust the ui elements color and feel wise to match the theme …
/// the orange fit the other aum namah shivaya better, it had orange accents"): Aum Namah Shivaya's warm gold, the rim of
/// its linga; Shiva Shiva's moonlit silver-blue, the snow of Kailash under the night. `accent` for the lettering and its
/// glow, `light` for the numbers' tops and the plainer words, `glint` for light passing over them, `ring` for the light
/// running round the button. The colours are the theme's (shared/theme/tokens.json, Tokens.Color), which the Android
/// app takes too.
struct InkPalette {
    let accent: Color, light: Color, glint: Color, ring: Color
    static func of(_ chant: Chant) -> InkPalette {
        switch chant {
        case .aumNamahShivaya:
            typealias Tones = Tokens.Color.AumNamahShivaya
            return InkPalette(accent: Color(Tones.accent), light: Color(Tones.light), glint: Color(Tones.glint),
                              ring: Color(Tones.ring))
        case .shivaShiva:
            typealias Tones = Tokens.Color.ShivaShiva
            return InkPalette(accent: Color(Tones.accent), light: Color(Tones.light), glint: Color(Tones.glint),
                              ring: Color(Tones.ring))
        }
    }
    func accent(_ opacity: Double) -> Color { accent.opacity(opacity) }
    /// Light turning to the accent, top to bottom: the large numbers.
    var lightToAccent: LinearGradient { LinearGradient(colors: [light, accent], startPoint: .top, endPoint: .bottom) }
}

extension Color {
    /// A theme colour (Tokens.Color), in sRGB as written.
    init(_ rgb: TokenRGB) { self.init(red: rgb.red, green: rgb.green, blue: rgb.blue) }
}
