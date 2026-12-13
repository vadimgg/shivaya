import SwiftUI

private typealias Style = Tokens.Typography.Session
private typealias Emphasis = Tokens.Emphasis.Session
private typealias Metrics = Tokens.Layout.Session
private typealias Motion = Tokens.Motion.Session

/// The session: the painting and the sung words, the count beneath, and after a tap the controls.
struct SessionView: View {
    @Environment(\.ink) private var ink
    let session: ChantSession
    let run: ChantSession.Run
    let kailash: KailashChoreography
    @State private var controls = Controls.hidden

    /// The controls after a tap: hidden, or shown until a moment (each touch sets it a few seconds on; they stay
    /// while paused).
    private enum Controls: Equatable {
        case hidden
        case shown(until: Date)
    }

    private var controlsShown: Bool { controls != .hidden }
    private var dimmed: Bool { session.displayChoice == .dimmed }
    private var fades: Bool { run.visuals != .off || session.display(at: session.elapsed).picture == .chant }
    private var fade: Animation? { fades ? .easeInOut(duration: Motion.fade) : nil }
    private var dimFade: Animation? { fades ? .easeInOut(duration: SessionDisplay.dimFade) : nil }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                sky
                switch run.chant {
                case .aumNamahShivaya:
                    AumLyrics(timeline: run.timeline, playback: session.playback, sample: lyricSample)
                case .shivaShiva:
                    ShivaLyrics(timeline: run.timeline, playback: session.playback, sample: lyricSample)
                }

                // paused: the painting holds still where it was, a little dimmed
                Color.black.opacity(session.playback == .paused ? Tokens.Color.Veil.paused : 0)
                    .ignoresSafeArea()
                    .allowsHitTesting(false)

                // the overlay needn't be drawn at the display's rate: the count, the time left and the notice change
                // slowly (the words have their own frame timing)
                TimelineView(.periodic(from: .now, by: 0.25)) { _ in
                    let t = session.elapsed
                    let display = session.display(at: t)
                    let notice = session.playback == .playing && display.notice == .settling
                    ZStack {
                        VStack(spacing: 0) {
                            Spacer()
                            switch session.playback {
                            case .paused: paused(t)
                            case .playing: playing(t, display)
                            }
                        }
                        .padding(.bottom, Metrics.bottom)
                        if session.playback == .paused {
                            Text("PAUSED")
                                .ink(Style.paused)
                                .foregroundStyle(ink.accent(Tokens.Emphasis.Accent.secondary))
                                .position(x: geo.size.width / 2, y: Stage.y(Metrics.pausedTitleY, in: geo))
                                .transition(.opacity)
                        }
                        if notice {
                            Text("settling into stillness  ·  tap to keep the visuals")
                                .ink(Tokens.Typography.caption)
                                .foregroundStyle(ink.light.opacity(Tokens.Emphasis.Text.soft))
                                .position(x: geo.size.width / 2, y: Stage.y(Stage.sessionNoticeY, in: geo))
                                .transition(.opacity)
                        }
                    }
                    .animation(fade, value: notice)
                }
            }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            guard session.playback == .playing else { return }
            let display = session.display(at: session.elapsed)
            if display.mode == .dimmed { session.choose(.stillness); return }       // a tap brightens it again
            if display.notice == .settling { session.choose(.visuals) } else { toggleControls() }
        }
        .animation(fade, value: session.playback)
        .animation(fade, value: controlsShown)
        .task(id: controls) { await hideControlsWhenDue() }
        #if DEBUG
        .onAppear {                                       // debug: `-controls` shows them, `-dim` dims at once
            let launch = DebugLaunch.current
            if launch.has(.controls) { controls = .shown(until: .distantFuture) }
            if launch.has(.dim) { DispatchQueue.main.asyncAfter(deadline: .now() + 1) { session.choose(.dimmed) } }
        }
        #endif
    }

    private func lyricSample() -> LyricSample {
        let t = session.elapsed
        let display = session.display(at: t)
        return LyricSample(time: t, dim: display.dim, animated: display.mode == .visuals)
    }

    /// Aum Namah Shivaya's painting, its light following the voice; or Shiva Shiva's picture: Kailash beneath the
    /// Milky Way, its storm following the chant, and with each "Shiva … Shiva" more of the sky about it; held still
    /// while paused and in stillness; dimmed beneath a veil. While the visuals have been off from the start, each
    /// shows its opening picture.
    @ViewBuilder private var sky: some View {
        switch run.chant {
        case .aumNamahShivaya:
            KindleSky(playback: session.playback) {
                let t = session.elapsed
                let display = session.display(at: t)
                // the opening picture only once fully still: waking, it follows the chant
                let picture: KindleLight.Picture =
                    display.picture == .chant || display.stillness < 1 ? .chant : .opening
                let level = picture == .chant && display.stillness < 1 ? session.sampleLevel() : 0
                return KindleLight(run.timeline, t: t, level: level, quiet: display.stillness, dim: display.dim,
                                   picture: picture, showWords: false)
            }
            .ignoresSafeArea()
        case .shivaShiva:
            ShivaBackdrop(veil: dimmed ? Tokens.Color.Veil.shivaDimmed : 0, storm: .baked) {
                let t = session.elapsed
                let display = session.display(at: t)
                let artworkTime = display.picture == .opening ? 0 : t
                let light = kailash.light(at: artworkTime, stormAmount: 1 - display.stillness)
                return .init(life: session.playback == .paused ? 0 : 1 - display.stillness, light: light)
            }
            .animation(dimFade, value: dimmed)
        }
    }

    /// While it plays: the count and time left stay visible. After a tap, pause in the middle and the
    /// choices beneath it: stillness, or in stillness the visuals and dimming. Dimmed, all of it fades nearly away.
    private func playing(_ t: Double, _ display: SessionDisplay.Sample) -> some View {
        let still = display.mode != .visuals
        let limit = run.limit
        return VStack(spacing: 0) {
            VStack(spacing: Metrics.controlsSpacing) {
                RoundButton(symbol: .pause, size: Metrics.pauseSize) { session.pause() }
                HStack(spacing: Metrics.wordSpacing) {
                    WordButton(still ? "VISUALS" : "STILLNESS") {
                        session.choose(still ? .visuals : .stillness)
                        showControls()
                    }
                    if still {
                        Circle().fill(ink.accent(Tokens.Emphasis.faint)).frame(width: 2.5, height: 2.5)
                        WordButton("DIM") {
                            session.choose(.dimmed)
                            controls = .hidden
                        }
                    }
                }
            }
            .opacity(controlsShown ? 1 : 0)
            .allowsHitTesting(controlsShown)
            .padding(.bottom, Metrics.controlsBottom)
            CountLabel(count: run.recited(at: t), target: limit?.count, animated: fades)
            timeLeft(t)
        }
        .opacity(dimmed ? Emphasis.dimmedControls : 1)
        .animation(dimFade, value: dimmed)
        .animation(fade, value: still)
        .transition(.opacity)
    }

    /// Beneath the count: the time left, or that it plays on.
    private func timeLeft(_ t: Double) -> some View {
        Text(run.limit.map { formatMinutes(max($0.endTime - t, 0)) + " remaining" } ?? "looping")
            .ink(Tokens.Typography.soft)
            .foregroundStyle(ink.light.opacity(Tokens.Emphasis.Text.soft))
            .padding(.top, Metrics.timeLeftTop)
    }

    /// Paused: resume, or end the session and go back to the start; where the chant stands, as while it plays.
    private func paused(_ t: Double) -> some View {
        VStack(spacing: 0) {
            RoundButton(symbol: .play, size: Metrics.playSize) {
                session.resume()
                showControls()
            }
                CountLabel(count: run.recited(at: t), target: run.limit?.count, animated: fades)
                .padding(.top, Metrics.countTop)
            timeLeft(t)
            Button { session.stop() } label: {
                let style = CapsuleButtonStyle(textStyle: Tokens.Typography.wide, verticalPadding: Metrics.endVertical,
                                              horizontalPadding: Metrics.endHorizontal,
                                              tint: ink.accent(Tokens.Emphasis.Accent.secondary),
                                              outline: ink.accent(Tokens.Emphasis.outline), lineWidth: 0.6)
                style.text("END & RETURN").modifier(style)
            }
            .buttonStyle(.plain)
            .padding(.top, Metrics.endTop)
        }
        .transition(.opacity)
    }

    private func toggleControls() {
        if controlsShown { controls = .hidden } else { showControls() }
    }

    /// Shows the controls for a few seconds more.
    private func showControls() { controls = .shown(until: .now.addingTimeInterval(Motion.controlsShown)) }

    /// The controls go once their time is up, unless the chant is paused. A touch since sets a new time, which
    /// restarts this (SwiftUI cancels the old wait, and when the view goes).
    private func hideControlsWhenDue() async {
        guard case let .shown(until) = controls else { return }
        do { try await Task.sleep(for: .seconds(min(max(until.timeIntervalSinceNow, 0), 86_400))) } catch { return }
        if session.playback == .playing { controls = .hidden }
    }
}

/// The session's pause and play: a circle of light with its symbol (CircleOfLight, shared with the Live Activity).
private struct RoundButton: View {
    @Environment(\.ink) private var ink
    let symbol: ChantIcon.Symbol
    let size: CGFloat
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            CircleOfLight(symbol: symbol, size: size, accent: ink.accent, look: .session)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(symbol == .play ? "Resume" : "Pause")
    }
}

/// Aum's Roman and Devanagari words rise and fade on the recording's cue, using the atlas's shared layout.
private struct AumLyrics: View {
    let timeline: ChantTimeline
    let playback: Playback
    let sample: () -> LyricSample
    @Environment(\.scenePhase) private var scenePhase
    @State private var artwork: [CGImage?] = []

    var body: some View {
        GeometryReader { geo in
            let scale = geo.size.width / MantraAtlas.screenWidth
            let slot = MantraAtlas.slot
            TimelineView(.animation(minimumInterval: 1.0 / 30, paused: playback == .paused || scenePhase != .active)) { _ in
                let now = sample()
                if let cycle = timeline.cycle(at: now.time), now.time < cycle.voiceEnd {
                    let (word, start, end) = cue(at: now.time, in: cycle)
                    if artwork.indices.contains(word), let image = artwork[word] {
                        let duration = end - start
                        let progress = min(max((now.time - start) / duration, 0), 1)
                        let fadeIn = min(Motion.wordFadeIn, 0.45 * duration)
                        let fadeOut = min(Motion.wordFadeOut, 0.45 * duration)
                        let opacity = now.animated
                            ? smoothstep(start, start + fadeIn, now.time) * (1 - smoothstep(end - fadeOut, end, now.time)) : 1
                        let rise = Tokens.Mantra.riseFrom + (Tokens.Mantra.riseTo - Tokens.Mantra.riseFrom) * progress
                        Image(decorative: image, scale: 2)
                            .resizable()
                            .frame(width: slot.width * scale, height: slot.height * scale)
                            .position(x: geo.size.width / 2, y: Stage.y(Stage.sessionWordY, in: geo)
                                + (slot.height / 2 - MantraAtlas.baseline + (now.animated ? rise : 0)) * scale)
                            .opacity(opacity * (1 - 0.92 * now.dim))
                    }
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .task { artwork = await Task.detached(priority: .userInitiated) { MantraAtlas.goldArtwork }.value }
    }

    private func cue(at time: Double, in cycle: ChantTimeline.Cycle) -> (Int, Double, Double) {
        if time < cycle.namah { return (0, cycle.aum, cycle.namah) }
        if time < cycle.shivaya { return (1, cycle.namah, cycle.shivaya) }
        return (2, cycle.shivaya, cycle.voiceEnd)
    }
}
