import SwiftUI

/// The change of chant on the start screen, and the screen's own clocks. A tap on the name begins it: from Aum, its
/// drop falls and Shiva's picture opens from the crown; from Shiva, a gust of snow crosses Kailash and the golden rim
/// emerges beneath it. The title crosses over, the tones ease to the new chant's, and the glow settles. Its phases run
/// here, on their own clock, apart from the view that draws them (SetupView, ChantChange.swift).
@MainActor
@Observable
final class ChantSwitch {
    struct Handoff {
        /// Dropping: Aum's drop falls toward the stone. Gathering: the snow gathers over Shiva's picture. Revealing:
        /// the new chant's picture opens and its title gathers. Settled: the picture is open and its glow settles.
        enum Phase: Equatable { case dropping, gathering, revealing, settled(at: Date) }

        /// How the change sets off. From Aum, a drop (one already on its way, or one the tap releases), whose landing
        /// opens Shiva's picture from the crown; from Shiva, the snow.
        enum Departure {
            case drop(KindleLight.RestingDrop, setsOffAt: Date)
            case snow
        }

        let from: Chant
        let tappedAt: Date
        let departure: Departure
        var phase: Phase

        var dropAt: Date? {
            switch departure {
            case .drop(_, let setsOffAt): setsOffAt
            case .snow: nil
            }
        }
        var revealAt: Date { dropAt?.addingTimeInterval(KindleLight.restingDropTime) ?? tappedAt }
        var effect: ChantChange.Effect {
            switch departure {
            case .drop: .crown
            case .snow: .snow
            }
        }
        var titleAt: Date { revealAt.addingTimeInterval(effect.titleDelay) }
        var isActive: Bool {
            if case .settled = phase { return false }
            return true
        }
    }

    /// How far into its change (at the effect's pace) the new title has gathered in full.
    static let titleGatheredAt = 2.7
    /// From the new picture's reveal until the change's light has left the controls.
    static let glowDuration = 8.0

    private let session: ChantSession
    private(set) var handoff: Handoff?
    private(set) var blizzard: BlizzardPlayback?
    /// Whose tones the lettering takes: the chant's, eased to the other's as it changes.
    private(set) var tone: Chant
    /// Since when Aum's resting rim has shown: its drops follow from it.
    private(set) var restingSince = Date()
    /// Since when Shiva's gusts have come (ShivaGusts).
    private(set) var gustsFrom = Date()
    /// When Aum's name was tapped while its last drop was still playing out: the change waits for that drop to finish
    /// (`tap`), and begins then. Nil with no tap waiting.
    private(set) var queuedAt: Date?
    private var running: Task<Void, Never>?
    private var queued: Task<Void, Never>?

    init(session: ChantSession) {
        self.session = session
        tone = session.chant
    }

    private var isAum: Bool { session.chant == .aumNamahShivaya }

    /// A change under way, until its picture has settled.
    var isActive: Bool { handoff?.isActive == true }
    /// A change under way, or one waiting for Aum's drop to play out: the start screen's other controls wait for it.
    var isBusy: Bool { isActive || queuedAt != nil }
    /// The chant whose title is dissolving as the new one gathers.
    var leaving: Chant? { handoff?.phase == .revealing ? handoff?.from : nil }
    /// Aum's tapped drop, while it is on its way.
    var hasSwitchDrop: Bool { isActive && handoff?.dropAt != nil }
    var beginBlocked: Bool { queuedAt != nil || hasSwitchDrop || handoff?.phase == .gathering }
    /// The drop carrying the change, on the resting rim's clock: Aum's picture shows it alone.
    var tappedDrop: KindleLight.RestingDrop? {
        guard let handoff, case let .drop(drop, _) = handoff.departure else { return nil }
        return drop
    }
    var effect: ChantChange.Effect { handoff?.effect ?? .crown }
    /// The snow is crossing the screen.
    var isSnowing: Bool { isActive && handoff?.effect == .snow }
    /// When Shiva's picture began to open from the crown, while it does.
    var crownRevealAt: Date? { handoff.flatMap { $0.isActive && $0.effect == .crown ? $0.revealAt : nil } }

    /// The pictures drawn: the chant's, or both while one gives way to the other.
    var pictures: [Chant] {
        guard let handoff, handoff.isActive else { return [session.chant] }
        return [handoff.from, handoff.from.other]
    }

    func appeared() {
        restingSince = Date()
        gustsFrom = restingSince
    }

    func disappeared() {
        running?.cancel()
        queued?.cancel()
        queuedAt = nil
        blizzard?.reset()
    }

    /// Readies Shiva's snow before it is needed.
    func prepareSnow() {
        if blizzard == nil { blizzard = BlizzardPlayback() }
    }

    /// Seconds into the change for the controls' light (60, long past, with none under way).
    func time(at date: Date) -> Double {
        guard let handoff, handoff.phase != .dropping else { return 60 }
        if handoff.effect == .crown {
            return date.timeIntervalSince(handoff.revealAt)
        }
        if case .settled(let at) = handoff.phase {
            return handoff.effect.duration + date.timeIntervalSince(at)
        }
        return blizzard?.elapsed ?? 0
    }

    /// Seconds into the title's change, at the effect's pace (60, long past, while the snow is still gathering).
    func titleTime(at date: Date) -> Double {
        handoff?.phase == .gathering ? 60 : (time(at: date) - effect.titleDelay) / effect.titlePace
    }

    /// Seconds since Shiva's latest gust rose, while its light lasts (ShivaGusts); −1 otherwise, and while the chant
    /// is changing.
    func gustAge(at date: Date) -> Double {
        guard !isAum, handoff == nil else { return -1 }
        return ShivaGusts.age(date.timeIntervalSince(gustsFrom))
    }

    /// A tap on the name: changes to the other chant, unless a change is under way. (Aum's title can take a tap once
    /// it is fully visible, even while the snow is fading.) While Aum's last drop is still playing out (landed, its
    /// light not yet folded back down to the rim), the tap waits for it: the drop finishes as it would have, untouched,
    /// and the change then begins as from a tap on the rim alone (`queuedAt`). Further taps while it waits do nothing.
    func tap() {
        guard session.screen.kind == .setup, queuedAt == nil else { return }
        let at = Date()
        if let handoff, handoff.isActive {
            guard handoff.from == .shivaShiva, let blizzard,
                  blizzard.elapsed >= handoff.effect.titleDelay + Self.titleGatheredAt * handoff.effect.titlePace
            else { return }
        } else if isAum, dropPlayingOut(at: at) != nil {
            queue(at: at)
            return
        }
        begin(at: at)
    }

    /// When Aum's last drop will have played out, while it is playing out at `at`; nil otherwise, and while another is
    /// on its way (that one carries the change, `departure`).
    private func dropPlayingOut(at: Date) -> Date? {
        let since = at.timeIntervalSince(restingSince)
        guard KindleLight.restingDropOnItsWay(since: since) == nil,
              let done = KindleLight.restingDropPlayingOut(since: since) else { return nil }
        return restingSince.addingTimeInterval(done)
    }

    /// Holds a tap on Aum's name, made at `at`, until its last drop has played out; then the change begins.
    private func queue(at: Date) {
        queuedAt = at
        queued = Task {
            while let done = dropPlayingOut(at: Date()) {
                do {
                    try await Task.sleep(for: .seconds(max(done.timeIntervalSinceNow, 0.001)))
                } catch {
                    return                                  // disappeared() has let the tap go
                }
            }
            queuedAt = nil
            if session.screen.kind == .setup { begin(at: Date()) }
        }
    }

    /// Sets the change to the other chant off, for a tap at `at`.
    private func begin(at: Date) {
        let phase: Handoff.Phase = isAum ? .dropping : .gathering
        let departure: Handoff.Departure
        if isAum {
            blizzard?.reset()
            departure = self.departure(forTapAt: at)
        } else {
            prepareSnow()
            blizzard?.start()
            departure = .snow
        }
        let cue = Handoff(from: session.chant, tappedAt: at, departure: departure, phase: phase)
        handoff = cue
        // Bring up the rim under the gust. Its first idle drop still follows the clearing snow.
        if phase == .gathering { restingSince = at.addingTimeInterval(-0.12) }
        running?.cancel()
        running = Task { await finish(cue) }
    }

    /// The drop that carries a tap at `at` on Aum's screen: the one already on its way (gathering under the title or
    /// falling) goes on unchanged and changes the chant as it lands; otherwise the tap releases one, after the title
    /// thread's usual lead-in.
    private func departure(forTapAt at: Date) -> Handoff.Departure {
        let since = at.timeIntervalSince(restingSince)
        let drop = KindleLight.restingDropOnItsWay(since: since)
            ?? KindleLight.RestingDrop(setOff: since + 0.13, index: 0)
        return .drop(drop, setsOffAt: restingSince.addingTimeInterval(drop.setOff))
    }

    private func reveal(_ cue: Handoff) {
        handoff = cue
        handoff?.phase = .revealing
        session.chant = cue.from.other
        withAnimation(.easeInOut(duration: 2 * cue.effect.titlePace)) { tone = session.chant }
    }

    private func finish(_ cue: Handoff) async {
        switch cue.effect {
        case .crown: await finishCrown(cue)
        case .snow: await finishSnow(cue)
        }
    }

    private func finishCrown(_ cue: Handoff) async {
        guard await wait(until: cue.titleAt, for: cue) else { return }
        reveal(cue)
        guard await wait(until: cue.revealAt.addingTimeInterval(cue.effect.duration + 0.05), for: cue) else { return }
        handoff?.phase = .settled(at: .now)
        guard await wait(until: cue.revealAt.addingTimeInterval(Self.glowDuration), for: cue) else { return }
        handoff = nil
        gustsFrom = .now                                    // Kailash has settled: its gusts begin
    }

    private func finishSnow(_ cue: Handoff) async {
        let started = await blizzard?.wait(until: cue.effect.titleDelay) ?? false
        guard isCurrent(cue) else { return }
        // Keep the incoming rim's first idle drop aligned with the actual movie start.
        restingSince = Date().addingTimeInterval(-(blizzard?.elapsed ?? 0) - 0.12)
        reveal(cue)
        if started {
            _ = await blizzard?.wait(until: cue.effect.duration)
            guard isCurrent(cue) else { return }
        }
        let settledAt = Date()
        handoff?.phase = .settled(at: settledAt)
        blizzard?.reset()
        guard await wait(until: settledAt.addingTimeInterval(Self.glowDuration - cue.effect.duration), for: cue)
        else { return }
        handoff = nil
    }

    private func wait(until date: Date, for cue: Handoff) async -> Bool {
        do {
            try await Task.sleep(for: .seconds(max(date.timeIntervalSinceNow, 0)))
        } catch {
            return false
        }
        return isCurrent(cue)
    }

    /// Whether this change is still the one under way, on the start screen.
    private func isCurrent(_ cue: Handoff) -> Bool {
        !Task.isCancelled && handoff?.tappedAt == cue.tappedAt && session.screen.kind == .setup
    }
}
