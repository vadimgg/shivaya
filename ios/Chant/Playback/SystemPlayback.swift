import AVFoundation
import MediaPlayer
import UIKit

/// The system's side of a session: Now Playing on the lock screen and in Control Center, the remote commands
/// (headphones, Control Center), an audio interruption pausing the chant, and the screen kept awake while a session is
/// under way. The commands reach the session through `handler`.
@MainActor
final class SystemPlayback {
    weak var handler: (any ChantPlaybackHandler)?
    private let registrations = Registrations()

    init() {
        let commands = MPRemoteCommandCenter.shared()
        register(commands.playCommand) { $0.perform(.resume, run: nil) }
        register(commands.pauseCommand) { $0.perform(.pause, run: nil) }
        register(commands.togglePlayPauseCommand) { handler in
            handler.nextAction.map { handler.perform($0, run: nil) } ?? .nothingPlaying
        }
        let interruption = NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification,
                                                                  object: nil, queue: .main) { [weak self] note in
            guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  AVAudioSession.InterruptionType(rawValue: raw) == .began else { return }
            MainActor.assumeIsolated { _ = self?.handler?.perform(.pause, run: nil) }
        }
        registrations.observers.append(interruption)
    }

    /// The run as playing or paused at `position` (session seconds), and the screen kept awake.
    func show(_ run: ChantSession.Run, _ playback: Playback, at position: Double) {
        UIApplication.shared.isIdleTimerDisabled = true
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: run.chant.title,
            MPNowPlayingInfoPropertyPlaybackRate: playback == .playing ? 1.0 : 0.0,
        ]
        if let limit = run.limit {
            info[MPMediaItemPropertyArtist] = "\(limit.count) \(Chant.roundUnit(for: limit.count))"
            info[MPMediaItemPropertyPlaybackDuration] = limit.endTime
            info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = position
        } else {
            info[MPMediaItemPropertyArtist] = "Looping"
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    /// Nothing under way: Now Playing cleared, and the screen free to sleep.
    func clear() {
        UIApplication.shared.isIdleTimerDisabled = false
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    private func register(_ command: MPRemoteCommand,
                          _ action: @escaping @MainActor (any ChantPlaybackHandler) -> ChantPlaybackOutcome) {
        let token = command.addTarget { @Sendable [weak self] _ in
            let perform: @MainActor () -> MPRemoteCommandHandlerStatus = {
                guard let handler = self?.handler else { return .noActionableNowPlayingItem }
                switch action(handler) {
                case .done: return .success
                case .refused: return .commandFailed
                case .nothingPlaying: return .noActionableNowPlayingItem
                }
            }
            // MediaPlayer needs the outcome before the handler returns. Execute inline when already on main.
            if Thread.isMainThread { return MainActor.assumeIsolated(perform) }
            return DispatchQueue.main.sync { perform() }
        }
        registrations.targets.append((command, token))
    }
}

/// The observers and command targets, removed when the playback goes.
private final class Registrations {
    var observers: [NSObjectProtocol] = []
    var targets: [(MPRemoteCommand, Any)] = []

    deinit {
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
        for (command, target) in targets { command.removeTarget(target) }
    }
}
