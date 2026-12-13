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

    var body: some View {
        GeometryReader { geo in
            ZStack {
                sky
                if run.chant == .shivaShiva {
                    ShivaLyrics(timeline: run.timeline, playback: session.playback) {
                        let t = session.elapsed
                        return (t, session.display(at: t).dim)
                    }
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
                        if notice {
                            Text("settling into stillness  ·  tap to keep the visuals")
                                .ink(Tokens.Typography.caption)
                                .foregroundStyle(ink.light.opacity(Tokens.Emphasis.Text.soft))
                                .position(x: geo.size.width / 2, y: Stage.y(Stage.sessionNoticeY, in: geo))
                                .transition(.opacity)
                        }
                    }
                    .animation(.easeInOut(duration: Motion.notice), value: notice)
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
        .animation(.easeInOut(duration: Motion.paused), value: session.playback)
        .animation(.easeInOut(duration: Motion.controls), value: controlsShown)
        .task(id: controls) { await hideControlsWhenDue() }
        #if DEBUG
        .onAppear {                                       // debug: `-controls` shows them, `-dim` dims at once
            let launch = DebugLaunch.current
            if launch.has(.controls) { controls = .shown(until: .distantFuture) }
            if launch.has(.dim) { DispatchQueue.main.asyncAfter(deadline: .now() + 1) { session.choose(.dimmed) } }
        }
        #endif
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
                                   picture: picture)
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
            .animation(.easeInOut(duration: SessionDisplay.dimFade), value: dimmed)
        }
    }

    /// While it plays: the count, always (and in stillness the time left too); after a tap, pause in the middle, the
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
            CountLabel(count: run.recited(at: t), target: limit?.count)
            timeLeft(t)
                .opacity(controlsShown || still ? 1 : 0)
        }
        .opacity(dimmed ? Emphasis.dimmedControls : 1)
        .animation(.easeInOut(duration: SessionDisplay.dimFade), value: dimmed)
        .animation(.easeInOut(duration: Motion.still), value: still)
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
            Text("PAUSED")
                .ink(Style.paused)
                .foregroundStyle(ink.accent(Tokens.Emphasis.Accent.secondary))
            RoundButton(symbol: .play, size: Metrics.playSize) {
                session.resume()
                showControls()
            }
                .padding(.top, Metrics.playTop)
            CountLabel(count: run.recited(at: t), target: run.limit?.count)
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
