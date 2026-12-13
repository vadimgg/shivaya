import Foundation
import Observation

/// The chant: which one, the plan chosen on the start screen (SessionPlan), and the session's phases: setup, playing,
/// paused, stopping, closing. A session under way is a `Live` value (its run, its recording and what its screen
/// shows), held by its phase and let go with it. The system's side (SystemPlayback) and the Live Activity follow the
/// phases.
@MainActor
@Observable
final class ChantSession {
    /// What the app shows: the start screen, a session (its run), or the end (its result).
    enum Screen {
        case setup, chanting(Run), closing(Result)

        /// Which screen, for the cross-fade between them.
        enum Kind { case setup, chanting, closing }

        var kind: Kind {
            switch self {
            case .setup: .setup
            case .chanting: .chanting
            case .closing: .closing
            }
        }
    }

    /// A session's plan, fixed at Begin.
    struct Run {
        let id = UUID()
        let chant: Chant
        let timeline: ChantTimeline
        let limit: SessionPlan.Limit?
        let visuals: ChantPreferences.Visuals

        func recited(at elapsed: Double) -> Int {
            let count = timeline.started(at: elapsed)
            return limit.map { min(count, $0.count) } ?? count
        }
    }

    struct Result {
        let chant: Chant
        let count: Int
        let seconds: Double
        let finishedAt: ContinuousClock.Instant
    }

    /// A session under way: its plan, its recording and what its screen shows, which end together.
    private struct Live {
        let run: Run
        let recording: ChantRecording
        let display: SessionDisplay
    }

    private enum Phase {
        case setup
        case playing(Live)
        case paused(Live)
        case stopping(Live)
        case closing(Result)

        var live: Live? {
            switch self {
            case let .playing(live), let .paused(live), let .stopping(live): live
            case .setup, .closing: nil
            }
        }
    }

    private let timelines = Dictionary(uniqueKeysWithValues: Chant.allCases.map { ($0, ChantTimeline.load($0.recording)) })
    func timeline(for chant: Chant) -> ChantTimeline { timelines[chant]! }

    private var phase = Phase.setup {
        didSet {
            // the recording goes with the phase that held it; with nothing under way, the system lets go too
            if let left = oldValue.live?.recording, left !== phase.live?.recording { left.release() }
            if phase.live == nil { system.clear() }
        }
    }

    var screen: Screen {
        switch phase {
        case .setup: .setup
        case let .playing(live), let .paused(live), let .stopping(live): .chanting(live.run)
        case let .closing(result): .closing(result)
        }
    }

    /// Paused only while a session is held; playing otherwise.
    var playback: Playback {
        if case .paused = phase { return .paused }
        return .playing
    }

    var playbackFailure: PlaybackFailure?
    let preferences = ChantPreferences()
    @ObservationIgnored private let system = SystemPlayback()
    @ObservationIgnored private let liveActivity = ChantLiveActivity()

    // MARK: Plan

    /// The chosen chant, saved as it changes (ChantPreferences).
    var chant: Chant {
        get { preferences.chant }
        set { preferences.chant = newValue }
    }

    /// The plan, from the chant, the measure picked and what is saved (ChantPreferences); a change to it is saved,
    /// only what changed.
    var plan: SessionPlan {
        get {
            SessionPlan(chant: chant, pickedMeasure: preferences.pickedMeasure,
                        lengthOptions: preferences.lengthOptions, chosenCounts: preferences.chosenCounts,
                        lists: preferences.choices)
        }
        set {
            if chant != newValue.chant { chant = newValue.chant }
            if preferences.pickedMeasure != newValue.pickedMeasure {
                preferences.pickedMeasure = newValue.pickedMeasure
            }
            if preferences.chosenCounts != newValue.chosenCounts { preferences.chosenCounts = newValue.chosenCounts }
            if preferences.choices != newValue.lists { preferences.choices = newValue.lists }
        }
    }

    var plannedLimit: SessionPlan.Limit? { limit(for: plan.target) }

    /// What `target` would come to for the chosen chant and measure (SessionPlan.limit).
    func limit(for target: SessionPlan.Target) -> SessionPlan.Limit? {
        plan.limit(for: target, in: timeline(for: chant))
    }

    init() {
        #if DEBUG                                           // debug: `-chant <name>` opens on that chant
        let launch = DebugLaunch.current
        if let c = launch.word("chant").flatMap(Chant.init(rawValue:)) { chant = c }
        if launch.has("loop") {
            plan.measure = launch.word("loop") == "minutes" ? .minutes : .rounds
            plan.target = .loop
        }
        #endif
        system.handler = self
        ChantActivityControl.handler = self
    }

    // MARK: The session's clock and screen

    /// Elapsed session time as heard, including completed repeats of the recording.
    var elapsed: Double {
        if let live = phase.live { return live.recording.elapsed }
        if case let .closing(result) = phase { return result.seconds }
        return 0
    }

    /// What the screen shows of the picture at `t` (the visuals, with no session under way).
    func display(at t: Double) -> SessionDisplay.Sample { phase.live?.display.sample(at: t) ?? .init() }

    /// The listener's choice of the visuals, stillness or dimming, once made this session.
    var displayChoice: SessionDisplay.Mode? { phase.live?.display.chosen }

    /// The listener chooses the visuals, stillness or dimming from now on this session.
    func choose(_ mode: SessionDisplay.Mode) { phase.live?.display.choose(mode, at: elapsed) }

    /// Smoothed loudness of the voice right now, 0…1.
    func sampleLevel() -> Double { phase.live?.recording.sampleLevel() ?? 0 }

    // MARK: Control

    func begin() {
        guard case .setup = phase else { return }
        playbackFailure = nil
        let run = Run(chant: chant, timeline: timeline(for: chant), limit: plannedLimit, visuals: preferences.visuals)
        let recording: ChantRecording
        do {
            recording = try ChantRecording(run, onTick: { [weak self] in self?.recordingTicked() },
                                           onEnd: { [weak self] end in self?.recordingEnded(end) })
            try recording.start()
        } catch {
            playbackFailure = error as? PlaybackFailure ?? .couldNotStart
            return
        }
        phase = .playing(Live(run: run, recording: recording, display: SessionDisplay(run)))
        system.show(run, .playing, at: 0)
        liveActivity.start(run, count: run.recited(at: 0))
    }

    @discardableResult
    func pause() -> Bool {
        guard case let .playing(live) = phase else { return false }
        live.recording.pause()
        phase = .paused(live)
        system.show(live.run, .paused, at: live.recording.position)
        liveActivity.paused(at: elapsed, count: live.run.recited(at: elapsed))
        return true
    }

    @discardableResult
    func resume() -> Bool {
        guard case let .paused(live) = phase else { return false }
        playbackFailure = nil
        do {
            try live.recording.resume()
        } catch {
            playbackFailure = error as? PlaybackFailure ?? .couldNotResume
            return false
        }
        phase = .playing(live)
        system.show(live.run, .playing, at: live.recording.position)
        liveActivity.resumed(at: elapsed, count: live.run.recited(at: elapsed))
        return true
    }

    /// Returns to setup, with a short fade if the chant is playing.
    func stop() {
        switch phase {
        case .paused:
            liveActivity.end()
            phase = .setup
        case let .playing(live):
            liveActivity.end()
            phase = .stopping(live)
            live.recording.fadeAway(over: 0.8) { [weak self] in
                guard let self, case let .stopping(current) = self.phase, current.recording === live.recording else {
                    return
                }
                self.phase = .setup
            }
        case .setup, .stopping, .closing:
            return
        }
    }

    func returnHome() {
        guard case .closing = phase else { return }
        liveActivity.end()
        phase = .setup
    }

    // MARK: The recording's reports

    /// Every 0.2 s while it plays: the rounds on the lock screen.
    private func recordingTicked() {
        guard case let .playing(live) = phase else { return }
        liveActivity.progress(count: live.run.recited(at: elapsed))
    }

    /// The recording ended by itself: the session is complete if it reached its last recitation's end, and otherwise
    /// failed. (While stopping, the fade decides.)
    private func recordingEnded(_ end: ChantRecording.End) {
        let live: Live
        switch phase {
        case let .playing(current), let .paused(current): live = current
        case .setup, .stopping, .closing: return
        }
        guard case let .played(t) = end, let limit = live.run.limit, t >= limit.fadeAt else {
            liveActivity.end()
            playbackFailure = if case .played = end { .endedEarly } else { .interrupted }
            phase = .setup
            return
        }
        let overran = max(t - limit.endTime, 0)
        let result = Result(chant: live.run.chant, count: limit.count, seconds: min(t, limit.endTime),
                            finishedAt: ContinuousClock.now.advanced(by: .seconds(-overran)))
        liveActivity.finish(count: limit.count, length: result.seconds, endedAt: Date().addingTimeInterval(-overran),
                            then: preferences.afterChant)
        phase = .closing(result)
    }

    // MARK: Debug

    #if DEBUG
    /// Debug: `-autostart <seconds>` begins a session and jumps into the recording (`-mute` to keep it silent,
    /// `-paused` to hold it paused there); `-freeze <seconds>` holds the session screen still at that moment;
    /// `-closing <count>` opens the end screen.
    func debugAutostart() {
        guard case .setup = phase else { return }
        let launch = DebugLaunch.current
        if let n = launch.number("closing") {
            let seconds = timeline(for: chant).duration(count: Int(n))
            phase = .closing(Result(chant: chant, count: Int(n), seconds: seconds, finishedAt: .now))
        } else if let t = launch.number("freeze") {
            begin()
            phase.live?.recording.freeze(at: t)
        } else if let t = launch.number("autostart") {
            begin()
            guard let recording = phase.live?.recording else { return }
            recording.jump(to: max(t, 0), volume: launch.has(.mute) ? 0 : 1)
            if launch.has(.paused) {
                DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self, weak recording] in
                    guard let self, let recording, self.phase.live?.recording === recording else { return }
                    self.pause()
                }
            }
        }
    }
    #endif
}

/// Pause and resume from the lock screen, the Dynamic Island, headphones and Control Center, and on interruptions.
extension ChantSession: ChantPlaybackHandler {
    func perform(_ action: ChantPlaybackAction, run: String?) -> ChantPlaybackOutcome {
        guard let live = phase.live, run.map({ $0 == live.run.id.uuidString }) ?? true else { return .nothingPlaying }
        let done = switch action {
        case .pause: pause()
        case .resume: resume()
        }
        return done ? .done : .refused
    }

    var nextAction: ChantPlaybackAction? {
        switch phase {
        case .playing: .pause
        case .paused: .resume
        case .setup, .stopping, .closing: nil
        }
    }
}
