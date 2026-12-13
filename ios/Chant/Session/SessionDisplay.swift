import Foundation
import Observation

/// What a session's screen shows of its picture: the visuals, stillness, or stillness dimmed nearly to black. It
/// settles into stillness by itself after the rounds Settings chose, unless the listener chooses first; a choice eases
/// from wherever the screen then stood. One for each run (ChantSession), sampled once a frame at the chant's time.
@MainActor
@Observable
final class SessionDisplay {
    enum Mode: Equatable { case visuals, stillness, dimmed }

    /// What the picture follows: its opening image, while the visuals have been off from the start and the listener
    /// hasn't asked for them; otherwise the chant (its light held, in stillness, where the chant has brought it).
    enum Picture { case opening, chant }

    /// A word on screen: the visuals are settling by themselves, and a tap keeps them.
    enum Notice { case settling }

    struct Sample {
        /// What the screen shows, or is becoming.
        var mode = Mode.visuals
        /// 0 the full visuals … 1 stillness.
        var stillness = 0.0
        /// 0 … 1 nearly black.
        var dim = 0.0
        var picture = Picture.chant
        var notice: Notice?
    }

    /// How long the screen takes to settle into stillness, or to wake from it.
    static let stillnessFade = Tokens.Motion.Session.stillnessFade
    /// How long dimming takes, either way: the picture's own fade, Shiva's veil and the controls.
    static let dimFade = Tokens.Motion.Session.dimFade

    /// How the screen begins: still, or with the visuals, settling after a few rounds or never.
    private enum Start {
        case still
        case visuals(settling: Settling?)
    }
    /// When the visuals settle by themselves: a word from `noticeAt`, the stillness easing in about `settleAt`.
    private struct Settling { let settleAt, noticeAt: Double }
    /// The listener's latest choice, made at `at` from where the screen then stood.
    private struct Choice { let mode: Mode; let at: Double; let from: Sample }

    private let start: Start
    private var picture: Picture
    private var choice: Choice?

    /// The listener's choice, once made this session.
    var chosen: Mode? { choice?.mode }

    init(_ run: ChantSession.Run) {
        switch run.visuals {
        case .off:
            start = .still
            picture = .opening
        case .throughout:
            start = .visuals(settling: nil)
            picture = .chant
        case .first(let rounds):
            start = .visuals(settling: Self.settling(after: rounds, in: run))
            picture = .chant
        }
    }

    func sample(at t: Double) -> Sample {
        if let choice {
            let still: Double = choice.mode == .visuals ? 0 : 1
            let dim: Double = choice.mode == .dimmed ? 1 : 0
            if picture == .opening { return Sample(mode: choice.mode, stillness: still, dim: dim, picture: picture) }
            return Sample(mode: choice.mode,
                          stillness: Self.ease(choice.from.stillness, to: still, from: choice.at, over: Self.stillnessFade, at: t),
                          dim: Self.ease(choice.from.dim, to: dim, from: choice.at, over: Self.dimFade, at: t),
                          picture: picture)
        }
        switch start {
        case .still:
            return Sample(mode: .stillness, stillness: 1, picture: picture)
        case .visuals(settling: nil):
            return Sample(picture: picture)
        case .visuals(settling: let s?):
            return Sample(mode: t >= s.settleAt - 1 ? .stillness : .visuals,
                          stillness: smoothstep(s.settleAt - 1, s.settleAt + 1.5, t),
                          picture: picture,
                          notice: t >= s.noticeAt && t < s.settleAt + 1.5 ? .settling : nil)
        }
    }

    /// The listener's choice from `t` on. Once the visuals have been asked for, the picture follows the chant for the
    /// rest of the session, in stillness too.
    func choose(_ mode: Mode, at t: Double) {
        choice = Choice(mode: mode, at: t, from: sample(at: t))
        if mode == .visuals { picture = .chant }
    }

    /// Settles after `rounds` if the chant goes on beyond them: Aum once that recitation has folded back into the
    /// dark (its word from the end of its voice); Shiva a second after that round (its word a few seconds before).
    private static func settling(after rounds: Int, in run: ChantSession.Run) -> Settling? {
        if let limit = run.limit, limit.count <= rounds { return nil }
        let i = rounds - 1
        let end = run.timeline.end(of: i)
        switch run.chant {
        case .aumNamahShivaya: return Settling(settleAt: KindleLight.folded(run.timeline, i), noticeAt: end)
        case .shivaShiva: return Settling(settleAt: end + 1, noticeAt: end - 4)
        }
    }

    private static func ease(_ a: Double, to b: Double, from start: Double, over seconds: Double, at t: Double) -> Double {
        a + (b - a) * smoothstep(start, start + seconds, t)
    }
}
