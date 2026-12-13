import SwiftUI

/// A count as the start screen shows its chosen one: Cormorant's figures, light turning to the accent, in the accent's
/// glow; brightening as light passes over it (`lit`), its glow and light fading away from the middle (`near`, 1 … 0).
/// The wheel, the count panel and the panel's dials all draw their counts with it, so the hand-over between them can't
/// be seen.
struct CountNumeral: View {
    @Environment(\.ink) private var ink
    let text: String
    var lit = Lit()
    var near = 1.0

    init(_ text: String, lit: Lit = Lit(), near: Double = 1) {
        self.text = text
        self.lit = lit
        self.near = near
    }

    var body: some View {
        let text = Text(self.text).ink(Tokens.Typography.countNumeral)
        text
            .foregroundStyle(ink.lightToAccent)
            .overlay(text                                             // brightening toward white
                .foregroundStyle(ink.glint.opacity(0.25 * lit.glow * near)))
            .overlay(LightBand(text: text, at: near > 0.5 ? lit.pass : -1))
            .shadow(color: ink.accent((Tokens.Emphasis.glow + 0.3 * lit.glow) * near), radius: 18 + 10 * lit.glow)
    }
}
