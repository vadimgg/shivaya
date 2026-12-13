import AVFoundation
import SwiftUI
import UIKit

/// Plays only the weather. The two live chant backdrops stay underneath the transparent movie.
@MainActor
final class BlizzardPlayback {
    let player: AVPlayer
    private var readiness: NSKeyValueObservation?
    /// Whether the movie has been started (until reset): only an idle player is primed for the next start.
    private enum State { case idle, playing }
    private var state = State.idle

    var elapsed: Double {
        let seconds = player.currentTime().seconds
        return seconds.isFinite ? max(0, seconds) : 0
    }

    init?(bundle: Bundle = .main) {
        guard let url = bundle.url(forResource: "kailash-blizzard", withExtension: "mov") else { return nil }
        player = AVPlayer(url: url)
        player.isMuted = true
        readiness = player.observe(\.status, options: [.initial, .new]) { [weak self] _, _ in
            Task { @MainActor in self?.prime() }
        }
    }

    func start() {
        state = .playing
        player.play()
    }

    /// Follow the movie's clock even when the first frame is late or playback briefly stalls.
    func wait(until time: Double) async -> Bool {
        let clock = ContinuousClock()
        var deadline = clock.now + .seconds(2)
        var last = elapsed
        while last < time {
            guard !Task.isCancelled, state == .playing, player.status != .failed,
                  player.currentItem?.status != .failed, clock.now < deadline else { return false }
            do { try await Task.sleep(for: .milliseconds(16)) } catch { return false }
            let now = elapsed
            if now > last { deadline = clock.now + .seconds(2) }
            last = now
        }
        return !Task.isCancelled
    }

    func reset() {
        guard state == .playing else { return }
        state = .idle
        player.pause()
        player.seek(to: .zero, toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] finished in
            guard finished else { return }
            Task { @MainActor in self?.prime() }
        }
    }

    private func prime() {
        guard player.status == .readyToPlay, state == .idle else { return }
        player.preroll(atRate: 1, completionHandler: nil)
    }
}

/// Gives the movie's sparse leading and trailing snow a direction at the edges of the screen.
struct BlizzardWeather: View {
    let movie: BlizzardPlayback
    let weather: Weather

    /// Whether the change of chant snows: its movie followed and shown, or held and hidden.
    enum Weather { case snowing, clear }

    var body: some View {
        TimelineView(.animation(paused: weather == .clear)) { _ in
            let t = weather == .snowing ? movie.elapsed : 0
            let entrance = smoothstep(0, 0.60, t)
            let departure = smoothstep(2.40, 3.20, t)
            ZStack {
                if t < 0.72 || t > 2.32 {
                    Canvas { context, size in
                        Self.drawEdgeFlakes(in: context, size: size, at: t)
                    }
                }
                BlizzardOverlay(player: movie.player)
                    .mask {
                        if entrance == 1 && departure == 0 {
                            Color.white
                        } else {
                            Rectangle().fill(ShaderLibrary.blizzardFeather(
                                .boundingRect, .float(entrance), .float(departure)
                            ))
                        }
                    }
            }
        }
        .opacity(weather == .snowing ? 1 : 0)
    }

    private static func drawEdgeFlakes(in context: GraphicsContext, size: CGSize, at t: Double) {
        let leading = t < 0.72
        for i in 0..<14 {
            // Stagger the trajectories so the flakes cross the edge one at a time.
            let lane = Double((i * 5) % 14) / 13
            let order = Double(i) / 13
            let age: Double
            let x, y, opacity: Double
            if leading {
                age = t - 0.28 * order
                x = -0.045 + (0.58 + 0.34 * lane) * age
                y = 0.69 + 0.34 * lane - 0.38 * age
                opacity = 1 - smoothstep(0.46, 0.72, t)
            } else {
                let exitAt = 2.92 + 0.29 * order
                age = t - (exitAt - 0.76)
                let xSpeed = 0.57 + 0.28 * lane
                x = 1.035 + xSpeed * (t - exitAt)
                y = 0.055 + 0.24 * lane - 0.44 * (t - exitAt)
                opacity = smoothstep(2.32, 2.57, t) * smoothstep(0.06, 0.33, age)
            }
            guard age >= 0, opacity > 0 else { continue }
            let width = 0.50 + 0.55 * lane
            let center = CGPoint(x: x * size.width, y: y * size.height + 2.5 * sin(age * 8 + Double(i)))
            var streak = Path()
            streak.move(to: CGPoint(x: center.x - width, y: center.y + width))
            streak.addLine(to: center)
            context.stroke(streak, with: .color(Color(Tokens.Color.blizzardStreak)
                .opacity((0.26 + 0.31 * lane) * opacity)), style: StrokeStyle(lineWidth: width, lineCap: .round))
        }
    }
}

struct BlizzardOverlay: UIViewRepresentable {
    let player: AVPlayer

    func makeUIView(context: Context) -> PlaybackView {
        let view = PlaybackView()
        view.isUserInteractionEnabled = false
        view.isOpaque = false
        view.video.isOpaque = false
        view.video.videoGravity = .resizeAspectFill
        view.video.player = player
        return view
    }

    func updateUIView(_ view: PlaybackView, context: Context) {
        if view.video.player !== player { view.video.player = player }
    }

    final class PlaybackView: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var video: AVPlayerLayer { layer as! AVPlayerLayer }
    }
}
