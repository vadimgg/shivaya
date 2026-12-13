import SwiftUI

/// How the incoming picture opens and when its light reaches the controls.
struct ChantChange {
    enum Effect {
        case crown, snow

        var duration: Double {
            switch self {
            case .crown: 3.8
            case .snow: 3.25
            }
        }
        var titleDelay: Double {
            switch self {
            case .crown: 0
            case .snow: 0.43 * duration
            }
        }
        var titlePace: Double {
            switch self {
            case .crown: 1
            case .snow: 0.46
            }
        }
    }

    let since: Double
    let size: CGSize
    let origin: UnitPoint
    let effect: Effect

    var progress: Double { min(max(since / effect.duration, 0), 1) }
    var feather: Double { 0.28 * size.height }

    private var reach: Double {
        hypot(size.width * max(origin.x, 1 - origin.x), size.height * max(origin.y, 1 - origin.y)) + feather
    }

    /// The crown reveal gathers speed through its middle and eases as it fills the screen.
    var easedProgress: Double { (1 - cos(.pi * progress)) / 2 }
    var radius: Double { reach * easedProgress }

    var kailashReveal: KailashRenderer.Reveal {
        let height = max(size.height, 1)
        return KailashRenderer.Reveal(
            origin: SIMD2(Float(origin.x), Float(origin.y)),
            radius: Float(radius / height),
            feather: Float(feather / height),
            sky: Float(smoothstep(0.85, 3.35, since)),
            stars: Float(smoothstep(1.55, 3.65, since))
        )
    }

    func time(to fraction: Double) -> Double {
        effect.duration * acos(1 - 2 * min(max(fraction, 0), 1)) / .pi
    }

    func arrival(atY y: Double) -> Double {
        let distance = abs(y - origin.y) * size.height
        switch effect {
        case .crown:
            return time(to: (distance + feather / 2) / reach)
        case .snow:
            return effect.duration * (0.46 + 0.12 * abs(y - origin.y))
        }
    }
}

struct BlizzardReveal: View {
    let playback: BlizzardPlayback?

    var body: some View {
        TimelineView(.animation) { _ in
            // The storm is at its thickest through this part of the 3.25s clip.
            Rectangle().opacity(smoothstep(1.48, 1.86, playback?.elapsed ?? 0))
        }
    }
}
