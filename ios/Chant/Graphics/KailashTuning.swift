import Foundation

/// The numbers Shiva Shiva's Kailash shares across the iOS app, the Android app, the offline preview and the storm
/// packer (shared/chant-assets/kailash.json), so each is set in one place.
struct KailashTuning: Decodable {
    /// How the sky is revealed with each sung "Shiva".
    struct Awareness: Decodable {
        /// How much is revealed after each word in turn; from the last on, all of it.
        let reach: [Double]
        /// How far each word's reveal holds back from its reach (as the breath is drawn), scaled by `phraseBreath`
        /// for the word that opens a phrase.
        let breath: Double
        let phraseBreath: Double
        /// Seconds after a word begins that more is revealed, and how long that takes.
        let delay: Double
        let ease: Double
        /// A silence longer than this between words opens a new phrase.
        let phraseGap: Double
    }

    /// The storm clip baked from Blender into the atlas: tools/pack_shiva_storm.py packs it to these numbers, the
    /// renderer checks the atlas against them and the shader samples it by them.
    struct Storm: Decodable {
        let frames: Int
        let fps: Double
        let columns: Int
        let rows: Int
        /// One frame of the blue plane (width, height px), and of each of the two colour planes.
        let tile: [Int]
        let chromaTile: [Int]
        /// Seconds into the clip when its sung phrase begins.
        let leadIn: Double

        /// The clip's length in seconds.
        var length: Double { Double(frames) / fps }
        var atlasSize: (width: Int, height: Int) { (tile[0] * columns, tile[1] * rows) }
        var chromaSize: (width: Int, height: Int) { (2 * chromaTile[0] * columns, chromaTile[1] * rows) }
    }

    /// The canvas the layers are drawn on (px), and Kailash's summit on it: the Blender bake, the export, the shader
    /// (KailashConstants.h) and the start screen's gusts all take them from here.
    let canvas: [Double]
    let summit: [Double]
    let awareness: Awareness
    let storm: Storm

    init?(json data: Data) {
        guard let tuning = try? JSONDecoder().decode(Self.self, from: data),
              tuning.storm.tile.count == 2, tuning.storm.chromaTile.count == 2, !tuning.awareness.reach.isEmpty,
              tuning.canvas.count == 2, tuning.summit.count == 2
        else { return nil }
        self = tuning
    }

    /// Where it is read from: the app's bundle. The offline preview points it at the repository's copy before
    /// anything draws.
    nonisolated(unsafe) static var url = Bundle.main.url(forResource: "kailash", withExtension: "json")

    static let current: KailashTuning = {
        guard let url, let data = try? Data(contentsOf: url), let tuning = KailashTuning(json: data) else {
            fatalError("kailash.json missing, or malformed")
        }
        return tuning
    }()
}
