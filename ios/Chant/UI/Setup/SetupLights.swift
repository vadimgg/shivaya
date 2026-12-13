import SwiftUI

private typealias Style = Tokens.Typography.Setup
private typealias Emphasis = Tokens.Emphasis.Setup

// The start screen's light: the mantra's name gathering light before each drop, the thread of light the drop is drawn
// down out of the letters, and the light of its landing passing through the controls.

/// The mantra's name: carved capitals in its chant's light turning to its accent, the Devanagari beneath, finer and quieter. Before a
/// drop of light falls, light gathers in it: running in from both ends of the name to its middle (`gather`, 0 … 1),
/// then passing down through the Devanagari (`pour`, 0 … 1 … 0) to where the drop forms beneath.
struct MantraTitle: View {
    var chant = Chant.aumNamahShivaya
    var gather = 0.0
    var pour = 0.0
    /// Its letters drifting apart (pt of extra tracking), as it dissolves or gathers when the chant changes.
    var spread = 0.0

    /// Its own chant's tones (both names are drawn while one gives way to the other).
    private var tone: InkPalette { .of(chant) }

    var body: some View {
        let title = Text(chant.latin).font(Ink.font(Style.mantraName)).tracking(Style.mantraName.tracking + spread)
        VStack(spacing: Tokens.Layout.Setup.mantraSpacing) {
            title
                .foregroundStyle(tone.lightToAccent)
                .overlay {
                    let highlight = title.foregroundStyle(glint)
                    ZStack {                                      // the glints, and their halo
                        highlight.blur(radius: 5)
                        highlight.blur(radius: 2)
                        highlight
                    }
                    .accessibilityHidden(true)
                }
                .shadow(color: tone.accent.opacity(Tokens.Emphasis.glow + 0.25 * sin(.pi * gather)), radius: 10)
            Text(chant.devanagari)
                .font(Ink.font(Style.mantraDevanagari))
                .tracking(Style.mantraDevanagari.tracking + spread * 0.6)
                .foregroundStyle(tone.accent.opacity(Emphasis.mantraDevanagari + 0.4 * pour))
                .shadow(color: tone.accent.opacity(0.6 * pour), radius: 9)
        }
    }

    /// Two glints of light, one from each end, meeting in the middle.
    private var glint: LinearGradient {
        let c = 0.5 * gather, w = 0.11, a = sin(.pi * gather)
        let light = tone.glint.opacity(a), none = Color.white.opacity(0)
        let stops: [Gradient.Stop] = [
            .init(color: none, location: 0), .init(color: none, location: max(0, c - w)),
            .init(color: light, location: c), .init(color: none, location: min(0.5, c + w)),
            .init(color: none, location: max(0.5, 1 - c - w)), .init(color: light, location: 1 - c),
            .init(color: none, location: min(1, 1 - c + w)), .init(color: none, location: 1),
        ]
        return LinearGradient(stops: stops, startPoint: .leading, endPoint: .trailing)
    }
}

/// A landing's light at something: how warm it is (`glow`) and the light passing through it (`pass`, 0 … 1).
struct Lit {
    var glow = 0.0
    var pass = -1.0
}

/// A band of light passing down through some lettering as the light reaches it (`at` 0 … 1 its passage, nothing
/// outside), with a soft halo.
struct LightBand: View {
    @Environment(\.ink) private var ink
    /// Which way the band passes: down through the lettering, or across it from left to right.
    enum Sweep { case down, across }

    let text: Text
    let at: Double
    var sweep = Sweep.down

    var body: some View {
        if at > 0 && at < 1 {
            let band = gradient
            ZStack {
                text.foregroundStyle(band).blur(radius: 4)
                text.foregroundStyle(band)
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }

    private var gradient: LinearGradient {
        let c = -0.25 + 1.5 * at, w = 0.32, a = 0.55 * sin(.pi * at)
        let clip = { (x: Double) in min(max(x, 0), 1) }
        let light = ink.glint.opacity(a)
        let (start, end): (UnitPoint, UnitPoint) = switch sweep {
        case .down: (.top, .bottom)
        case .across: (.leading, .trailing)
        }
        return LinearGradient(stops: [
            .init(color: .clear, location: 0), .init(color: .clear, location: clip(c - w)),
            .init(color: light, location: clip(c)), .init(color: .clear, location: clip(c + w)),
            .init(color: .clear, location: 1),
        ], startPoint: start, endPoint: end)
    }
}

/// Two lights running round a capsule's outline from its top, one each way, meeting at its bottom (`at` 0 … 1 where
/// they are, `alpha` how bright).
struct RingRun: View {
    @Environment(\.ink) private var ink
    let at: Double
    let alpha: Double

    var body: some View {
        if alpha > 0.01 {
            let ring = gradient
            ZStack {
                Capsule().strokeBorder(ring, lineWidth: 2).blur(radius: 3)
                Capsule().strokeBorder(ring, lineWidth: 0.8)
            }
            .allowsHitTesting(false)
        }
    }

    private var gradient: AngularGradient {
        // from the top (0) round to the bottom (0.5): a bright head, a short tail of light behind it
        let r = 0.5 * at, tail = 0.18, lead = 0.03, a = 0.65 * alpha
        let light = ink.ring.opacity(a)
        let clip = { (x: Double, lo: Double, hi: Double) in min(max(x, lo), hi) }
        return AngularGradient(stops: [
            .init(color: .clear, location: 0), .init(color: .clear, location: clip(r - tail, 0, 0.5)),
            .init(color: light, location: clip(r, 0, 0.5)), .init(color: .clear, location: clip(r + lead, 0, 0.5)),
            .init(color: .clear, location: clip(1 - r - lead, 0.5, 1)), .init(color: light, location: clip(1 - r, 0.5, 1)),
            .init(color: .clear, location: clip(1 - r + tail, 0.5, 1)), .init(color: .clear, location: 1),
        ], center: .center, startAngle: .degrees(-90), endAngle: .degrees(270))
    }
}

/// A fine thread of light drawn quickly down out of the letters to where the drop forms: it runs down as the light
/// flows through the Devanagari, and the drop leaves from its end at once, the thread following it away
/// (`phase`: seconds from the moment the drop forms).
struct DripThread: View {
    @Environment(\.ink) private var ink
    let top: CGFloat
    let bottom: CGFloat
    let phase: Double?

    var body: some View {
        if let p = phase {
            let grown = smoothstep(-0.13, 0.0, p)                       // run down from the letters
            let pinched = smoothstep(0.0, 0.07, p)                       // and follows the drop away
            let length = bottom - top
            let from = CGFloat(pinched) * length, to = CGFloat(grown) * length
            let a = smoothstep(-0.14, -0.08, p) * (1 - smoothstep(0.04, 0.09, p))
            if to > from + 0.5 && a > 0.01 {
                let thread = LinearGradient(colors: [ink.accent(0.25 * a),
                                                     Color(Tokens.Color.dropThread).opacity(0.85 * a)],
                                            startPoint: .top, endPoint: .bottom)
                ZStack(alignment: .top) {
                    Capsule().fill(thread).frame(width: 3.5, height: to - from).blur(radius: 2.5).offset(y: from)
                    Capsule().fill(thread).frame(width: 1.1, height: to - from).offset(y: from)
                }
                .frame(width: 12, height: length, alignment: .top)
                .allowsHitTesting(false)
            }
        }
    }
}
