import Foundation

/// Aum Namah Shivaya's numbers, shared by the iOS app, the Android app, the offline preview and the tools
/// (shared/chant-assets/aum.json), so each is set in one place: the painting's canvas and places on it (image px), and
/// the choreography's timings (KindleLight). The shader's tuning is in the same file, compiled in through
/// KindleConstants.h (tools/shader_constants.py).
struct AumTuning: Decodable {
    struct Timings: Decodable {
        let fallTime, restingDropTime, darkBefore, sessionDropTop, restingGather: Double
        let hang, pull, restingPull: Double
        let gathering, slowing, settling, turning: Double
    }

    let canvas: [Double]
    let heart: [Double]
    let base: [Double]
    /// Where the drop lands on the painting (image px): the beam's foot in the shader and the start screen's reveal.
    let dropImpact: [Double]
    let timings: Timings

    init?(json data: Data) {
        guard let tuning = try? JSONDecoder().decode(Self.self, from: data),
              [tuning.canvas, tuning.heart, tuning.base, tuning.dropImpact].allSatisfy({ $0.count == 2 }) else { return nil }
        self = tuning
    }

    /// Where it is read from: the app's bundle. The offline preview points it at the repository's copy before
    /// anything draws.
    nonisolated(unsafe) static var url = Bundle.main.url(forResource: "aum", withExtension: "json")

    static let current: AumTuning = {
        guard let url, let data = try? Data(contentsOf: url), let tuning = AumTuning(json: data) else {
            fatalError("aum.json missing, or malformed")
        }
        return tuning
    }()
}
