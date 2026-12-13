import ActivityKit
import Foundation

/// The session on the lock screen and in the Dynamic Island (the ChantActivity extension draws it). ChantSession tells
/// it where the chant stands, in session seconds; it keeps the activity's own calendar clock (when the session began,
/// as if it had never paused, set again at each resume so the countdown ticks by itself) and sends only what changed.
/// After the chant it leaves the meditation timer, or "Shanti", for a while; Return or End takes it away. Its requests
/// to ActivityKit run one after another, in the order they were made.
@MainActor
final class ChantLiveActivity {
    typealias State = ChantActivityAttributes.ContentState

    /// What it shows: nothing, a session under way (with what was last sent and its clock), or one that has ended and
    /// lingers until it is dismissed.
    private enum Shown {
        case nothing
        case session(Activity<ChantActivityAttributes>, sent: State, clock: Clock)
        case ended(Activity<ChantActivityAttributes>)
    }

    /// The session on the calendar: when it began as if it had never paused, and its length (nil when looping).
    private struct Clock {
        let start: Date
        let length: TimeInterval?
        var end: Date? { length.map(start.addingTimeInterval) }

        /// Set so that `elapsed` seconds have gone by now.
        init(elapsed: Double, length: TimeInterval?) {
            start = Date().addingTimeInterval(-elapsed)
            self.length = length
        }
    }

    private var shown = Shown.nothing
    private var lastRequest: Task<Void, Never>?

    init() {
        // anything left from a launch that ended without taking its activity away
        enqueue { for old in Activity<ChantActivityAttributes>.activities { await old.end(nil, dismissalPolicy: .immediate) } }
    }

    /// A session begins: its clock starts now.
    func start(_ run: ChantSession.Run, count: Int) {
        end()
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        let clock = Clock(elapsed: 0, length: run.limit?.endTime)
        let state = State(phase: .chanting(start: clock.start, end: clock.end), count: count)
        let attributes = ChantActivityAttributes(chant: run.chant, run: run.id.uuidString, total: run.limit?.count)
        guard let activity = try? Activity.request(attributes: attributes, content: .init(state: state, staleDate: nil))
        else { return }
        shown = .session(activity, sent: state, clock: clock)
    }

    /// Playing again `elapsed` seconds in: its clock set again from now.
    func resumed(at elapsed: Double, count: Int) {
        guard case let .session(activity, _, previous) = shown else { return }
        let clock = Clock(elapsed: elapsed, length: previous.length)
        send(State(phase: .chanting(start: clock.start, end: clock.end), count: count), to: activity, clock: clock)
    }

    /// The rounds as they go by while it plays: sent only when the count changes.
    func progress(count: Int) {
        guard case let .session(activity, sent, clock) = shown, case .chanting = sent.phase else { return }
        send(State(phase: sent.phase, count: count), to: activity, clock: clock)
    }

    /// Paused `elapsed` seconds in: the time left (or chanted, when looping) held still.
    func paused(at elapsed: Double, count: Int) {
        guard case let .session(activity, _, clock) = shown else { return }
        let held = clock.length.map { max($0 - elapsed, 0) } ?? elapsed
        send(State(phase: .paused(clock: held, length: clock.length), count: count), to: activity, clock: clock)
    }

    /// The chant is over (at `endedAt`, after `length` seconds): then the meditation timer counting up for an hour, or
    /// "Shanti" for a quarter of an hour, unless Return takes it away first.
    func finish(count: Int, length: TimeInterval, endedAt: Date, then after: ChantPreferences.AfterChant) {
        guard case let .session(activity, _, _) = shown else { return }
        let (phase, lingering): (State.Phase, TimeInterval) = switch after {
        case .meditationTimer: (.meditating(since: endedAt), 3600)
        case .shanti: (.complete(length: length), 900)
        }
        shown = .ended(activity)
        let content = ActivityContent(state: State(phase: phase, count: count), staleDate: nil)
        enqueue { await activity.end(content, dismissalPolicy: .after(.now + lingering)) }
    }

    /// Takes it away now, under way or lingering.
    func end() {
        switch shown {
        case .nothing:
            return
        case let .session(activity, _, _), let .ended(activity):
            shown = .nothing
            enqueue { await activity.end(nil, dismissalPolicy: .immediate) }
        }
    }

    private func send(_ state: State, to activity: Activity<ChantActivityAttributes>, clock: Clock) {
        guard case let .session(_, sent, _) = shown, state != sent else { return }
        shown = .session(activity, sent: state, clock: clock)
        enqueue { await activity.update(.init(state: state, staleDate: nil)) }
    }

    /// Runs `request` once the one before it has finished.
    private func enqueue(_ request: @escaping @MainActor () async -> Void) {
        let previous = lastRequest
        lastRequest = Task {
            await previous?.value
            await request()
        }
    }
}
