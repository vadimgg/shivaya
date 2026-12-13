import AVFoundation

/// One playing of a run's recording: its AVAudioPlayer and the audio session while it lasts, the clock heard through
/// it (the loop's repeats included, less the output's latency), the voice's loudness, and its fades. ChantSession
/// decides what happens when, and lets the recording go when the phase that holds it ends (`release()`); the recording
/// keeps its own time and reports how it ended.
@MainActor
final class ChantRecording {
    /// How it ended by itself: played through to a moment (session seconds), or stopped by an error.
    enum End { case played(through: Double), failed }

    /// Where it stands: playing, paused, or let go (after which it reports nothing).
    private enum State { case paused, playing, released }
    /// Its volume once risen: full, or fading out (after the last recitation, or on Stop).
    private enum Volume { case full, fadingOut }

    private let player: AVAudioPlayer
    private let limit: SessionPlan.Limit?
    private let delegate = FinishDelegate()
    private let onTick: () -> Void
    private let onEnd: (End) -> Void
    private var state = State.paused
    private var volume = Volume.full
    private var timer: Timer?
    private var routeObserver: NSObjectProtocol?
    private var outputLatency = 0.0
    private var positionAtPlay = 0.0          // session seconds when it last began to play
    private var playStartedAt = 0.0           // the host's uptime then
    private var level = 0.0
    private var levelSampledAt: Double?
    #if DEBUG
    private var frozenAt: Double?
    #endif

    /// Prepared, silent and paused: `start()` plays it. `onTick` comes every 0.2 s while it plays; `onEnd` once, when
    /// it ends by itself.
    init(_ run: ChantSession.Run, onTick: @escaping () -> Void, onEnd: @escaping (End) -> Void) throws {
        guard let url = Bundle.main.url(forResource: run.chant.recording, withExtension: "flac") else {
            throw PlaybackFailure.missingRecording
        }
        let player: AVAudioPlayer
        do {
            player = try AVAudioPlayer(contentsOf: url)
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        } catch {
            throw PlaybackFailure.couldNotStart
        }
        guard abs(player.duration - run.timeline.duration) <= 1.0 / player.format.sampleRate else {
            throw PlaybackFailure.cueMismatch
        }
        player.numberOfLoops = run.limit.map { Int(ceil($0.endTime / player.duration)) - 1 } ?? -1
        player.isMeteringEnabled = true
        player.volume = 0
        self.player = player
        limit = run.limit
        self.onTick = onTick
        self.onEnd = onEnd
        player.delegate = delegate
        delegate.onFinish = { [weak self] succeeded in self?.finished(succeeded) }
    }

    /// Plays from the start, rising in over 2.5 s.
    func start() throws {
        try play(or: .couldNotStart)
        player.setVolume(1, fadeDuration: 2.5)
        let timer = Timer(timeInterval: 0.2, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.tick() }
        }
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
        routeObserver = NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification,
                                                               object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.measureLatency() }
        }
    }

    func pause() {
        guard state == .playing else { return }
        positionAtPlay = position
        player.pause()
        state = .paused
    }

    func resume() throws { try play(or: .couldNotResume) }

    /// Stop while it plays: it fades away over `seconds`, ticking no more, then `done` (unless let go meanwhile).
    func fadeAway(over seconds: Double, then done: @escaping () -> Void) {
        volume = .fadingOut
        timer?.invalidate()
        timer = nil
        player.setVolume(0, fadeDuration: seconds)
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds) { [weak self] in
            guard let self, self.state != .released else { return }
            done()
        }
    }

    /// Lets go of the player, its timer and the audio session. Nothing is reported after.
    func release() {
        guard state != .released else { return }
        state = .released
        timer?.invalidate()
        timer = nil
        routeObserver.map(NotificationCenter.default.removeObserver)
        routeObserver = nil
        player.delegate = nil
        player.stop()
        Self.deactivateAudio()
    }

    // MARK: Its clock

    /// Elapsed session time as heard: its position less the output's latency.
    var elapsed: Double {
        #if DEBUG
        if let frozenAt { return frozenAt }
        #endif
        return max(position - outputLatency, 0)
    }

    /// Where it is in the session, the loop's repeats included.
    var position: Double {
        guard state == .playing else { return positionAtPlay }
        // The audio position supplies the phase. The host clock identifies the pass even between UI updates.
        let phaseTime = player.currentTime
        let expected = positionAtPlay + ProcessInfo.processInfo.systemUptime - playStartedAt
        let passes = max(((expected - phaseTime) / player.duration).rounded(), 0)
        return passes * player.duration + phaseTime
    }

    /// Smoothed loudness of the voice right now, 0…1: rising quickly, falling slowly, by the time since it was last
    /// asked (the steps are a 60th of a second's), so the response is the same at any frame rate.
    func sampleLevel() -> Double {
        let now = ProcessInfo.processInfo.systemUptime
        let steps = levelSampledAt.map { min(max(now - $0, 0), 0.1) * 60 } ?? 1
        levelSampledAt = now
        guard player.isPlaying else {
            level *= pow(0.9, steps)
            return level
        }
        player.updateMeters()
        let db = Double(max(player.averagePower(forChannel: 0),
                            player.averagePower(forChannel: min(1, player.numberOfChannels - 1))))
        let target = min(max((db + 42) / 36, 0), 1)
        let rate = target > level ? 0.25 : 0.06
        level += (target - level) * (1 - pow(1 - rate, steps))
        return level
    }

    // MARK: Internals

    private func play(or failure: PlaybackFailure) throws {
        guard state == .paused else { return }
        do { try AVAudioSession.sharedInstance().setActive(true) } catch { throw failure }
        guard player.play() else {
            Self.deactivateAudio()
            throw failure
        }
        playStartedAt = ProcessInfo.processInfo.systemUptime
        state = .playing
        measureLatency()
    }

    /// Fades the chant out after its last recitation, and ends at the session's end.
    private func tick() {
        guard state == .playing, player.isPlaying else { return }
        onTick()
        guard let limit else { return }
        let t = position
        if volume == .full && t >= limit.fadeAt {
            volume = .fadingOut
            player.setVolume(0, fadeDuration: max(limit.endTime - limit.fadeAt, 0.8))
        }
        if t >= limit.endTime { onEnd(.played(through: t)) }
    }

    /// The player finished all its loops, or failed to decode.
    private func finished(_ succeeded: Bool) {
        guard state != .released else { return }
        onEnd(succeeded ? .played(through: Double(max(player.numberOfLoops, 0) + 1) * player.duration) : .failed)
    }

    private func measureLatency() {
        let a = AVAudioSession.sharedInstance()
        outputLatency = min(max(a.outputLatency + a.ioBufferDuration, 0), 0.5)
    }

    private static func deactivateAudio() {
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    #if DEBUG
    /// Debug: jumps `t` seconds into the session at once, at `volume`.
    func jump(to t: Double, volume: Float) {
        player.currentTime = t.truncatingRemainder(dividingBy: player.duration)
        positionAtPlay = t
        playStartedAt = ProcessInfo.processInfo.systemUptime
        player.setVolume(volume, fadeDuration: 0)
    }

    /// Debug: holds the session's screen at `t`.
    func freeze(at t: Double) {
        player.pause()
        frozenAt = t
    }
    #endif
}

private final class FinishDelegate: NSObject, AVAudioPlayerDelegate {
    var onFinish: (@MainActor (Bool) -> Void)?

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        DispatchQueue.main.async { [weak self] in self?.onFinish?(flag) }
    }

    func audioPlayerDecodeErrorDidOccur(_ player: AVAudioPlayer, error: (any Error)?) {
        DispatchQueue.main.async { [weak self] in self?.onFinish?(false) }
    }
}
