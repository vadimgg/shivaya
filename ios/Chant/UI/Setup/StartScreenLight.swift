import Foundation
import Observation

/// The light over the start screen's title and controls: on Aum's screen, each resting drop's glints running into the
/// title, the thread drawing it out of the letters and its landing's light spreading down to the controls; on Shiva's,
/// each gust's moonlight; while the chant changes, the wave's. When light is passing it says so (`state`), so the
/// title and controls are drawn each frame only then (SetupView), and between, the last frame stands.
@MainActor
@Observable
final class StartScreenLight {
    /// Whether light is passing over the title and controls.
    enum State { case idle, lit }

    /// What the schedule runs from: restarted when the chant, its clocks or a change of chant begin.
    struct Schedule: Hashable {
        let chant: Chant
        let restingSince: Date
        let gustsFrom: Date
        let changeTappedAt: Date?
    }

    /// The light at one moment: the title's (its glints gathering, the light pouring down through it), the thread's,
    /// and at any height on the screen, the controls'.
    struct Moment {
        var gather = 0.0
        var pour = 0.0
        /// Seconds from the moment the current or coming drop gathers, while the thread of light shows; nil otherwise.
        var thread: Double?
        fileprivate let since: Double
        fileprivate let change: Double
        fileprivate let gust: Double
        fileprivate let landed: Double?
        fileprivate let wave: ChantChange

        /// The light at a control `y` down the screen (a fraction of its height): the brightest of a landing's, the
        /// changing wave's and a gust's.
        @MainActor func light(atY y: Double) -> Lit {
            let light = StartScreenLight.controlLight(atY: y, since: since, change: change, landed: landed, wave: wave)
            guard gust >= 0 else { return light }
            let passing = StartScreenLight.lit(since: gust, arrive: ShivaGusts.arrival(atY: y))
            return passing.glow > light.glow ? passing : light
        }
    }

    private let session: ChantSession
    private let change: ChantSwitch
    private(set) var state = State.idle

    init(session: ChantSession, change: ChantSwitch) {
        self.session = session
        self.change = change
    }

    private var isAum: Bool { session.chant == .aumNamahShivaya }

    var schedule: Schedule {
        Schedule(chant: session.chant, restingSince: change.restingSince, gustsFrom: change.gustsFrom,
                 changeTappedAt: change.handoff?.tappedAt)
    }

    /// The light at `date`, for a change of chant's `wave`.
    func moment(at date: Date, wave: ChantChange) -> Moment {
        let since = date.timeIntervalSince(change.restingSince)
        let drop = isAum || change.hasSwitchDrop ? Self.dropLight(since: since, only: change.tappedDrop) : nil
        return Moment(gather: drop?.gather ?? 0, pour: drop?.pour ?? 0, thread: drop?.thread, since: since,
                      change: change.time(at: date), gust: change.gustAge(at: date), landed: drop?.landed, wave: wave)
    }

    /// Follows the light, `lit` while it passes and `idle` between: from just before each of Aum's drops gathers until
    /// its landing's light has settled on Begin, and through each of Shiva's gusts. While the chant changes, it ends:
    /// every frame is drawn then. Run for each `schedule`.
    func follow() async {
        while !Task.isCancelled && change.handoff == nil {
            let origin = isAum ? change.restingSince : change.gustsFrom
            let (now, until) = isAum ? Self.dropLight(since: Date().timeIntervalSince(origin))
                                     : Self.gustLight(since: Date().timeIntervalSince(origin))
            state = now
            let since = Date().timeIntervalSince(origin)
            do { try await Task.sleep(for: .seconds(max(until - since, 0.05))) } catch { return }
        }
        state = .idle
    }

    /// Aum's light `since` seconds into the screen, and until when it lasts.
    private static func dropLight(since: Double) -> (State, until: Double) {
        let drops = KindleLight.restingDrops(since: since)
        // a landing's light reaches Begin (on the tallest screens, ~1.7 s below the linga) and settles over 2.8 s
        let settled = KindleLight.restingDropTime + 0.15 + 1.7 + 2.8 + 0.1
        let gathers = KindleLight.restingGather + 0.03   // the title's glints run in this long before a drop leaves
        if let next = drops.next, since >= next - gathers { return (.lit, next + settled) }
        if let last = drops.last, since < last + settled { return (.lit, last + settled) }
        return (.idle, (drops.next ?? .infinity) - gathers)
    }

    /// Shiva's light `since` seconds into its gusts, and until when it lasts.
    private static func gustLight(since: Double) -> (State, until: Double) {
        let (last, next) = ShivaGusts.around(since)
        if let last, since < last + ShivaGusts.span { return (.lit, last + ShivaGusts.span) }
        return (.idle, next)
    }

    // MARK: The light of the drops

    /// The title's light, the last landing time and the thread phase for the same sample of the drop schedule (or
    /// `only` the drop carrying a change of chant).
    private static func dropLight(since: Double, only drop: KindleLight.RestingDrop?)
        -> (gather: Double, pour: Double, landed: Double?, thread: Double?) {
        let drops = KindleLight.restingDrops(since: since, only: drop)
        // the glints run in over half a second (eased), the light flows down through the Devanagari as they meet,
        // and the drop leaves at once
        let lead = KindleLight.restingGather
        let gather = drops.next.map { smoothstep($0 - lead, $0 - lead + 0.5, since) } ?? 0
        // Keep the title's pour on the departing slot until the tapped drop has fallen.
        let pour = (drop?.setOff ?? drops.next).map {
            smoothstep($0 - 0.2, $0 - 0.04, since) * (1 - smoothstep($0 + 0.02, $0 + 0.3, since))
        } ?? 0
        let landed = drops.last.map { $0 + KindleLight.restingDropTime }
        let thread = threadPhase(since: since, last: drops.last, next: drops.next)
        return (gather < 1 ? gather : 0, pour, landed, thread)
    }

    /// Seconds from the moment the current or coming drop gathers (negative before it), while it matters for the
    /// thread of light that draws it out of the letters; nil otherwise.
    private static func threadPhase(since: Double, last: Double?, next: Double?) -> Double? {
        if let last, since - last < 0.6 { return since - last }
        guard let next, since - next > -0.5 else { return nil }
        return since - next
    }

    /// The brighter of the landing's light and the switching wave at this control.
    fileprivate static func controlLight(atY y: Double, since: Double, change: Double, landed: Double?,
                                         wave: ChantChange) -> Lit {
        let landing = reached(since: since, landed: landed, at: (y - Stage.kindleY) * wave.size.height)
        let passing = change < ChantSwitch.glowDuration ? lit(since: change, arrive: wave.arrival(atY: y)) : Lit()
        return passing.glow > landing.glow ? passing : landing
    }

    /// A landing's light reaching something `distance` pt from the linga's foot, spreading out at 320 pt a second:
    /// `glow`, how it warms as the light arrives and settles again over a couple of seconds; `pass`, the light passing
    /// through it (0 … 1, nothing outside).
    private static func reached(since: Double, landed: Double?, at distance: Double) -> Lit {
        guard let landed else { return Lit() }
        return lit(since: since, arrive: landed + 0.15 + max(distance, 0) / 320)
    }

    /// Light arriving at something at `arrive`: it warms, a band passes through it, and it settles again.
    fileprivate static func lit(since: Double, arrive: Double) -> Lit {
        Lit(glow: smoothstep(arrive, arrive + 0.3, since) * (1 - smoothstep(arrive + 0.6, arrive + 2.8, since)),
            pass: (since - arrive) / 0.75)
    }
}
