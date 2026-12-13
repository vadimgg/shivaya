import SwiftUI

/// The shared playback display inputs for a lyric.
struct LyricSample {
    let time: Double
    let dim: Double
    let animated: Bool
}

/// The words follow the audible track even in stillness, with the same dimming and pause veil as the session.
struct ShivaLyrics: View {
    let timeline: ChantTimeline
    let playback: Playback
    /// Where the chant is, and how dimmed the screen.
    let sample: () -> LyricSample

    @Environment(\.scenePhase) private var scenePhase

    static let echoTime = 1.18
    private static let subline: CGFloat = 95
    private static let palette = InkPalette.of(.shivaShiva)
    private static let mask: Image? = {
        guard let slot = MantraAtlas.glowImage(for: .init(latin: "SHIVA", devanagari: "शिव"),
                                               subline: subline) else { return nil }
        return Image(decorative: slot, scale: 1)
    }()

    var body: some View {
        GeometryReader { geo in
            if let mask = Self.mask {
                let width = min(geo.size.width, geo.size.height * 0.62)
                let scale = width / MantraAtlas.screenWidth
                let slot = MantraAtlas.slot
                TimelineView(.animation(minimumInterval: 1.0 / 30, paused: playback == .paused || scenePhase != .active)) { _ in
                    let sample = sample()
                    if let cue = timeline.shivaWord(at: sample.time, release: sample.animated ? Self.echoTime : 0) {
                        let level = sample.animated ? Self.light(at: sample.time, in: cue)
                            : (ink: 1.0, glow: 1.0, offset: 0.0, maskEdge: Double(slot.height))
                        Rectangle()
                            .fill(ShaderLibrary.shivaLyric(
                                .float(slot.width * scale),
                                .float2(slot),
                                .float3(Self.subline - 15, MantraAtlas.baseline, MantraAtlas.capHeight),
                                .float2(level.ink, level.glow), .float2(level.maskEdge, level.offset),
                                .color(Self.palette.light), .color(Self.palette.accent), .image(mask)
                            ))
                            .frame(width: slot.width * scale, height: slot.height * scale)
                            .position(x: geo.size.width / 2,
                                      y: Stage.y(0.62, in: geo)
                                          + (slot.height / 2 - MantraAtlas.baseline + level.offset) * scale)
                            .opacity(1 - 0.92 * sample.dim)
                    }
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    /// Peak late in the sung vowel. Let the print and its wider glow recede at different rates.
    static func light(at t: Double, in cue: Range<Double>) -> (ink: Double, glow: Double, offset: Double, maskEdge: Double) {
        let start = cue.lowerBound, end = cue.upperBound
        let peak = start + 0.62 * (end - start)
        let gather = smoothstep(start, peak, t)
        let ink = gather * (1 - smoothstep(peak, end + 0.92, t))
        let glow = gather * (1 - smoothstep(peak, end + echoTime, t))
        // Keep rising at the same slow pace while the brightness swells and releases.
        let age = min(max(t - start, 0), end + echoTime - start)
        return (ink, glow, 31 - 9.5 * age, 69 + 49 * gather)
    }
}
