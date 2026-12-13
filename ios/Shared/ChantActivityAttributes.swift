import ActivityKit
import AppIntents
import Foundation

/// A chant session on the lock screen and in the Dynamic Island (the ChantActivity extension draws it), started, kept
/// up to date and ended by the app (ChantLiveActivity.swift). Compiled into both.
struct ChantActivityAttributes: ActivityAttributes {
    /// The chant: its names, tones and artwork.
    let chant: Chant
    /// The session it shows (ChantSession.Run's id): its button acts on that session only.
    let run: String
    let total: Int?             // rounds planned; nil when it plays until stopped

    struct ContentState: Codable, Hashable {
        /// Where the session stands, with the times each state shows. The clocks tick by themselves between updates.
        enum Phase: Codable, Hashable {
            /// Counting down to `end`, the session having begun at `start` as if it had never paused; looping (no
            /// end), counting up from `start`.
            case chanting(start: Date, end: Date?)
            /// Held still: the seconds left of the session's `length`, or (looping, no length) the seconds chanted.
            case paused(clock: TimeInterval, length: TimeInterval?)
            /// After the chant, in meditation: counting up from `since`.
            case meditating(since: Date)
            /// After the chant: its length.
            case complete(length: TimeInterval)
        }

        var phase: Phase
        /// Rounds begun (as the session counts them).
        var count: Int
    }
}

/// Pause or resume the chant from outside its screen: the lock screen and Dynamic Island, headphones, an interruption.
enum ChantPlaybackAction: String, AppEnum {
    case pause, resume

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Chant playback"
    static let caseDisplayRepresentations: [ChantPlaybackAction: DisplayRepresentation] = [
        .pause: "Pause", .resume: "Resume",
    ]
}

/// What became of a request to pause or resume: done, refused (already so, or it couldn't), or no session to act on.
enum ChantPlaybackOutcome { case done, refused, nothingPlaying }

/// The app's session as these requests reach it (ChantSession).
@MainActor
protocol ChantPlaybackHandler: AnyObject {
    /// Pauses or resumes the session `run`, or whichever is under way when it is nil.
    func perform(_ action: ChantPlaybackAction, run: String?) -> ChantPlaybackOutcome
    /// What a toggle would do now: pause while it plays, resume while paused; nil with nothing under way.
    var nextAction: ChantPlaybackAction? { get }
}

/// Where the Live Activity's button finds the session: a LiveActivityIntent runs in the app's process, which plays it.
@MainActor
enum ChantActivityControl {
    static weak var handler: (any ChantPlaybackHandler)?
}

/// The Live Activity's pause or resume button: the action it showed, for the session it showed, so a late tap can't
/// undo a change made in the app since, or act on a later session.
struct ChantPlaybackIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Pause or Resume the Chant"
    static let isDiscoverable = false

    @Parameter(title: "Action") var action: ChantPlaybackAction
    @Parameter(title: "Session") var run: String

    init() {}

    init(_ action: ChantPlaybackAction, run: String) {
        self.action = action
        self.run = run
    }

    func perform() async throws -> some IntentResult {
        let action = action, run = run
        await MainActor.run { _ = ChantActivityControl.handler?.perform(action, run: run) }
        return .result()
    }
}
