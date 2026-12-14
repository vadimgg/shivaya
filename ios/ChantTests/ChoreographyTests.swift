import Foundation
import Testing
@testable import Chant

/// The skies' choreography sampled at fixed moments and compared with shared/fixtures, which Android's tests read too.
@Suite struct ChoreographyTests {
    static let step = 0.25
    /// The voice level the Aum samples are given: steady, so the fixture doesn't depend on the recording's sound.
    static let level = 0.6

    static let kindleFields = [
        "t", "progress", "gain", "presence", "fall", "charge", "fed", "glowing", "cosmos", "seed", "resting",
        "dropTop", "quiet", "quietRim", "dim", "dropTime", "hang", "pull", "energy", "voice", "clock", "entering",
        "aumFormed", "aumGone", "aumDevanagari", "namahFormed", "namahGone", "namahDevanagari",
        "shivayaFormed", "shivayaGone", "shivayaDevanagari",
    ]

    static func row(_ t: Double, _ l: KindleLight) -> [Double] {
        [t, l.progress, l.gain, l.presence, l.fall, l.charge, l.fed, l.glowing, l.cosmos, l.seed, l.resting,
         l.dropTop, l.quiet, l.quietRim, l.dim, l.dropTime, l.hang, l.pull, l.energy, l.voice, l.clock, l.entering]
            + l.words.flatMap { [Double($0.x), Double($0.y), Double($0.z)] }
    }

    /// Rounded to 1e-9, well inside the comparison's 1e-6, to keep the files small.
    static func rounded(_ rows: [[Double]]) -> [[Double]] {
        rows.map { $0.map { ($0 * 1e9).rounded() / 1e9 } }
    }

    @Test func aumSession() throws {
        let timeline = ChantTimeline.load("chant-loop")
        let rows = Fixture.times(through: 2 * timeline.duration, step: Self.step).map { t in
            Self.row(t, KindleLight(timeline, t: t, level: Self.level))
        }
        try Fixture.check(Fixture(about: "KindleLight(chant-loop, t:, level: \(Self.level)) every \(Self.step) s over "
                                      + "two loops of chant-loop.json",
                                  fields: Self.kindleFields, rows: Self.rounded(rows)),
                          named: "aum-choreography")
    }

    /// Stillness, half dimmed: only the rim, glowing softly on each "Aum", and the words.
    @Test func aumStillness() throws {
        let timeline = ChantTimeline.load("chant-loop")
        let rows = Fixture.times(through: timeline.duration, step: Self.step).map { t in
            Self.row(t, KindleLight(timeline, t: t, level: Self.level, quiet: 1, dim: 0.5))
        }
        try Fixture.check(Fixture(about: "KindleLight(chant-loop, t:, level: \(Self.level), quiet: 1, dim: 0.5) every "
                                      + "\(Self.step) s over one loop of chant-loop.json",
                                  fields: Self.kindleFields, rows: Self.rounded(rows)),
                          named: "aum-stillness")
    }

    /// The opening picture (visuals off from the start): the rim at rest and the words, nothing else of the chant.
    @Test func aumOpeningPicture() {
        let timeline = ChantTimeline.load("chant-loop")
        let chant = KindleLight(timeline, t: 4, level: 0, quiet: 1)
        let opening = KindleLight(timeline, t: 4, level: 0, quiet: 1, picture: .opening)
        #expect(opening.quietRim == 0.8)
        #expect(opening.words == chant.words)
        #expect(opening.presence == 0 && opening.fall == -1 && opening.progress == 0)
        #expect(chant.quietRim > 0.8, "the chant's rim glows on its Aum")
    }

    /// A quiet screen's drop plays out from its landing until the light it brought has left the stone (what a tap on
    /// Aum's name waits for, ChantSwitch).
    @Test func restingDropPlaysOutUntilTheStoneHasFolded() {
        let landed = 3.5 + KindleLight.restingDropTime
        let done = landed + KindleLight.restingFolded
        #expect(KindleLight.restingDropPlayingOut(since: 2) == nil, "before the first drop")
        #expect(KindleLight.restingDropPlayingOut(since: landed - 0.01) == nil, "falling")
        #expect(KindleLight.restingDropPlayingOut(since: landed) == done, "landed")
        #expect(KindleLight.restingDropPlayingOut(since: done - 0.01) == done)
        #expect(KindleLight.resting(since: done - 0.5).presence > 0)
        #expect(KindleLight.restingDropPlayingOut(since: done) == nil, "played out")
        let rim = KindleLight.resting(since: done)
        #expect(rim.presence + rim.entering + rim.fed + rim.charge == 0, "the stone back to the rim alone")
    }

    /// The quiet screens' rim alone is drawn 30 times a second; a drop and the session's light, 60.
    @Test func framesPerSecond() {
        #expect(KindleLight.resting(since: 2).framesPerSecond == 30, "before the first drop")
        #expect(KindleLight.resting(since: 3.6).framesPerSecond == 60, "a drop falling")
        #expect(KindleLight.resting(since: 6).framesPerSecond == 60, "its splash and the stone it woke")
        #expect(KindleLight.resting(since: 10.5).framesPerSecond == 30, "between drops")
        #expect(KindleLight.resting(since: 6, drops: false).framesPerSecond == 30, "the closing screen")
        let timeline = ChantTimeline.load("chant-loop")
        #expect(KindleLight(timeline, t: 6, level: 0.6).framesPerSecond == 60, "a session")
        #expect(KindleLight(timeline, t: 6, level: 0, quiet: 1).framesPerSecond == 30, "stillness")
    }

    @Test func aumResting() throws {
        let rows = Fixture.times(through: 90, step: Self.step).map { t in Self.row(t, KindleLight.resting(since: t)) }
        try Fixture.check(Fixture(about: "KindleLight.resting(since:) every \(Self.step) s for 90 s: the quiet "
                                      + "screens' rim and their uneven drops",
                                  fields: Self.kindleFields, rows: Self.rounded(rows)),
                          named: "aum-resting")
    }

    @Test func kailash() throws {
        let timeline = ChantTimeline.load("shiva-loop")
        let choreography = KailashChoreography(timeline: timeline, tuning: .current)
        let rows = Fixture.times(through: 2 * timeline.duration, step: Self.step).map { t -> [Double] in
            let l = choreography.light(at: t, stormAmount: 1)
            let s = l.storm
            return [t, l.aware, l.shiva, l.gust, s?.time ?? -1, s?.atlasTime ?? -1, Double(s?.phraseIndex ?? -1),
                    s?.amount ?? 0]
        }
        try Fixture.check(Fixture(about: "KailashChoreography(shiva-loop, kailash.json).light(at:, stormAmount: 1) "
                                      + "every \(Self.step) s over two loops of shiva-loop.json; storm fields -1 when "
                                      + "there is none",
                                  fields: ["t", "aware", "shiva", "gust", "stormTime", "stormAtlasTime",
                                           "stormPhraseIndex", "stormAmount"],
                                  rows: Self.rounded(rows)),
                          named: "kailash-choreography")
    }
}
