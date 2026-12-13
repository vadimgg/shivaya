import SwiftUI

/// A circle of light with a symbol in it ("pause", "play"): the session's pause and play, and the Live Activity's. One
/// drawing with a look for each place: the session's larger circles take a softer gradient and a glow; the lock
/// screen's smaller ones a larger symbol, a flat, brighter fill and no glow.
struct CircleOfLight: View {
    struct Look {
        /// The symbol's size against the circle's, and its opacity.
        let symbolScale: Double
        let symbol: Double
        /// The fill's opacity at the top and bottom, the outline's, and the glow's.
        let fillTop: Double
        let fillBottom: Double
        let stroke: Double
        let glow: Double

        static let session = Look(symbolScale: 0.26, symbol: Tokens.Emphasis.Accent.strong,
                                  fillTop: Tokens.Emphasis.Session.roundFillTop,
                                  fillBottom: Tokens.Emphasis.Session.roundFillBottom,
                                  stroke: Tokens.Emphasis.Session.roundStroke, glow: Tokens.Emphasis.Session.roundGlow)
        static let liveActivity = Look(symbolScale: 0.32, symbol: 1,
                                       fillTop: Tokens.Emphasis.LiveActivity.toggleFill,
                                       fillBottom: Tokens.Emphasis.LiveActivity.toggleFill,
                                       stroke: Tokens.Emphasis.LiveActivity.toggleStroke, glow: 0)
    }

    let symbol: ChantIcon.Symbol
    let size: CGFloat
    let accent: Color
    let look: Look

    /// The glow only where the look has one: the lock screen's draws none.
    @ViewBuilder var body: some View {
        if look.glow > 0 {
            circle.shadow(color: accent.opacity(look.glow), radius: 16)
        } else {
            circle
        }
    }

    private var circle: some View {
        ChantIcon(symbol, size: size * look.symbolScale * 1.25)
            .foregroundStyle(accent.opacity(look.symbol))
            .offset(x: symbol == .play ? size * 0.03 : 0)       // the triangle's weight, centred
            .frame(width: size, height: size)
            .background(Circle().fill(LinearGradient(colors: [accent.opacity(look.fillTop),
                                                              accent.opacity(look.fillBottom)],
                                                     startPoint: .top, endPoint: .bottom)))
            .overlay(Circle().stroke(accent.opacity(look.stroke), lineWidth: 0.7))
    }
}
