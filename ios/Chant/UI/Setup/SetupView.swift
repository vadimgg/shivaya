import SwiftUI

private typealias Metrics = Tokens.Layout.Setup

/// The start screen, for either chant: its name at the top, its picture, and beneath, always in the same place, how
/// long to chant, Begin, and a link to Settings.
///
/// Aum Namah Shivaya's picture is the linga resting as a golden rim where the session will find it; now and then the
/// session's own "Aum" plays on it, its drop of light dripping from the name, and each landing's light spreads out to
/// the controls in turn (StartScreenLight, SetupLights.swift). Shiva Shiva's is the user's painting, quietly alive
/// (MeditationSky).
///
/// A tap on Aum's title releases a drop. Its impact opens Shiva's picture from the crown. On the return, a gust
/// crosses Kailash and the golden rim emerges beneath it.
struct SetupView: View {
    @Bindable var session: ChantSession
    /// The change of chant, and the screen's clocks and tones (ChantSwitch).
    @State private var change: ChantSwitch
    /// The light passing over the title and controls (StartScreenLight).
    @State private var light: StartScreenLight
    /// Shiva's storm, held while its start screen shows so its session begins with it (StormAtlasStore).
    @State private var stormAtlas: KailashRenderer.StormAtlas?
    @State private var titleBottom: CGFloat?           // where the Devanagari ends on screen (pt from the top)
    // internal, not private: the debug launch drives them (StartScreenDebug.swift)
    @State var settings = SettingsOverlay.hidden
    @State var countPanel = CountPanel.closed
    @State private var reminder = ChantReminder()
    @AccessibilityFocusState private var footerFocused: Bool

    /// Settings over the start screen: hidden, shown, or closing (its lines still leaving, SettingsMotion), when it
    /// stays mounted until they have gone.
    var showsSettings: Bool { settings == .shown }

    /// The mantra's name heads the screen; the drops gather just beneath it, at the end of a thread of light from
    /// its letters, and fall onto the linga.
    static let titleY = Stage.Setup.titleY
    private static let dripGap = Metrics.dripGap      // from the Devanagari's foot to where the drop gathers (pt)
    /// Between the number's measures and Begin: low enough on the screen to leave Shiva's seat clear.
    private static let controlsGap = Metrics.controlsGap
    private static let footerHeight = Metrics.footerHeight
    private static let footerGap = Metrics.footerGap
    private static let footerBottom = Metrics.footerBottom
    /// Where the controls sit (fractions of the screen's height), for the light that reaches them.
    private static let numberY = Stage.Setup.numberY, wordsY = Stage.Setup.wordsY, beginY = Stage.Setup.beginY

    init(session: ChantSession) {
        self.session = session
        let change = ChantSwitch(session: session)
        _change = State(initialValue: change)
        _light = State(initialValue: StartScreenLight(session: session, change: change))
    }

    private var isAum: Bool { session.chant == .aumNamahShivaya }

    var body: some View {
        GeometryReader { geo in
            let h = Stage.fullHeight(geo)
            let screen = CGSize(width: geo.size.width, height: h)
            let origin = waveOrigin(in: screen)
            let wave = ChantChange(since: 0, size: screen, origin: origin, effect: change.effect)
            ZStack {
                backdrop(dropTop: dropTop(screenHeight: h), screen: screen, origin: origin)
                if let blizzard = change.blizzard {
                    BlizzardWeather(movie: blizzard, weather: change.isSnowing ? .snowing : .clear)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                        .ignoresSafeArea()
                }

                TimelineView(.animation(minimumInterval: change.isActive ? nil : 1.0 / 30,
                                        paused: change.handoff == nil && light.state == .idle)) { tl in
                    titleAndPlan(in: geo, at: tl.date, wave: wave)
                }
                .allowsHitTesting(!showsSettings)
                .accessibilityHidden(showsSettings || countPanel != .closed)

                // Settings and the count panel lie under the same veil, the picture faint beneath it
                Color.black.opacity(linesAway ? SettingsMotion.veil : 0)
                    .animation(SettingsMotion.veil(linesAway ? .coming : .going), value: linesAway)
                    .ignoresSafeArea()
                    .allowsHitTesting(false)
                if settings != .hidden {
                    SettingsView(preferences: session.preferences, reminder: reminder, overlay: settings,
                                 titleTop: max(Stage.y(Self.titleY, in: geo), 0),
                                 footerHeight: Self.footerHeight + Self.footerGap + Self.footerBottom) {
                        setSettingsVisible(false)
                    }
                    .allowsHitTesting(showsSettings)
                    .accessibilityHidden(!showsSettings)
                }
            }
        }
        // the count panel, its chosen count where the wheel showed it, its name where the chant's stood
        .overlayPreferenceValue(ChosenValueBounds.self) { bounds in
            GeometryReader { proxy in
                if countPanel != .closed, let bounds {
                    let chosen = proxy[bounds]
                    CountPanelView(session: session, panel: $countPanel, center: CGPoint(x: chosen.midX, y: chosen.midY),
                                   titleTop: max(Stage.y(Self.titleY, in: proxy), 0),
                                   footerTop: proxy.size.height - Self.footerHeight - Self.footerBottom)
                }
            }
        }
        .overlay(alignment: .bottom) { settingsButton.padding(.bottom, Self.footerBottom) }
        .environment(\.ink, .of(change.tone))
        .onPreferenceChange(TitleBottom.self) { titleBottom = $0 }
        .onAppear { change.appeared() }
        .task(id: light.schedule) { await light.follow() }
        .onDisappear { change.disappeared() }
        .lettingGo($settings)
        .lettingGo($countPanel)
        .task {
            // Prepare the incoming rim while Kailash is idle so its first frame doesn't hold up the gust.
            if !isAum { await Task.detached(priority: .utility) { _ = KindleSky.renderer }.value }
        }
        .task(id: session.chant) {
            guard !isAum else { stormAtlas = nil; return }
            change.prepareSnow()
            stormAtlas = await StormAtlasStore.atlas()
        }
        .sensoryFeedback(.impact(flexibility: .soft, intensity: 0.6), trigger: session.chant)
        .planFeedback(session)
        #if DEBUG
        .task { await followDebugLaunch() }                 // StartScreenDebug.swift
        #endif
    }

    private func waveOrigin(in screen: CGSize) -> UnitPoint {
        guard screen.width > 0, screen.height > 0 else { return .center }
        let hit = KindleRenderer.dropImpact(in: screen, baseY: Stage.kindleY)
        return UnitPoint(x: hit.x / screen.width, y: hit.y / screen.height)
    }

    private func backdrop(dropTop: Double, screen: CGSize, origin: UnitPoint) -> some View {
        ForEach(change.pictures, id: \.self) { c in
            picture(c, dropTop: dropTop, screen: screen, origin: origin)
                .mask {
                    if change.isSnowing, c == .aumNamahShivaya {
                        BlizzardReveal(playback: change.blizzard)
                    } else {
                        Color.white
                    }
                }
                .ignoresSafeArea()
        }
    }

    private func titleAndPlan(in geo: GeometryProxy, at date: Date, wave: ChantChange) -> some View {
        let moment = light.moment(at: date, wave: wave)
        let reach = moment.light(atY:)
        return ZStack {
            VStack(spacing: 0) {
                Spacer().frame(height: max(Stage.y(Self.titleY, in: geo), 0))
                Button(action: changeChant) {
                    title(change: change.titleTime(at: date), gather: moment.gather, pour: moment.pour)
                        .contentShape(Rectangle().inset(by: -12))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(session.chant.title)
                .accessibilityHint("Switch to \(session.chant.other.title)")
                .accessibilityIdentifier("chant-switch")
                .background(GeometryReader { g in
                    Color.clear.preference(key: TitleBottom.self, value: g.frame(in: .global).maxY)
                })
                .modifier(away(fromButton: 2))
                Spacer(minLength: 0)
                CountChoice(session: session, number: reach(Self.numberY), words: reach(Self.wordsY),
                            focus: countPanel == .closed ? .wheel : .panel, openCounts: openCountPanel)
                    .animation(changing(at: Self.numberY, wave: wave), value: session.chant)
                    .modifier(away(fromButton: 1))
                Spacer().frame(height: Self.controlsGap)
                BeginButton(lit: reach(Self.beginY)) {
                    guard !change.beginBlocked else { return }
                    session.begin()
                }
                .disabled(change.beginBlocked)
                .modifier(away(fromButton: 0))
                Spacer().frame(height: Self.footerHeight + Self.footerGap)
            }
            .padding(.bottom, Self.footerBottom)
            .frame(maxWidth: .infinity)
            if let tb = titleBottom {
                DripThread(top: tb - 6, bottom: tb + Self.dripGap, phase: moment.thread)
                    .position(x: geo.size.width / 2,
                              y: (tb - 6 + tb + Self.dripGap) / 2 - geo.safeAreaInsets.top)
                    .modifier(away(fromButton: 2))
            }
        }
    }

    /// The start screen's lines give way to Settings, or to the count panel.
    private var linesAway: Bool { showsSettings || countPanel.isShown }

    /// A line of the start screen giving way (SettingsMotion): 0 is Begin, nearest the button. The count's own line
    /// (1) gives way to Settings only: the count panel takes its count over in place, and its words give way inside it.
    private func away(fromButton i: Int) -> some ViewModifier {
        SettingsAway((i == 1 ? showsSettings : linesAway) ? .going : .coming, fromButton: i)
    }

    /// The footer's link: Settings, or Back from Settings or the count panel (from its dials, back to its list).
    private var settingsButton: some View {
        Button {
            if countPanel.isShown {
                withAnimation(CountPanelMotion.dials) { countPanel.back() }
            } else {
                setSettingsVisible(!showsSettings)
            }
        } label: {
            SettingsLink(open: linesAway)
                .padding(.horizontal, 16)
                .frame(minHeight: Self.footerHeight)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!linesAway && change.isActive)
        .accessibilityFocused($footerFocused)
        .accessibilityIdentifier(linesAway ? "settings-back" : "settings-open")
    }

    /// Each line animates itself (SettingsMotion); the settings layer stays, closing, until it has gone again.
    func setSettingsVisible(_ visible: Bool) {
        settings = visible ? .shown : .closing
        if !visible { footerFocused = true }
    }


    /// A tap on the chosen count opens the count panel, unless Settings is open or the chant is changing.
    func openCountPanel() {
        guard countPanel == .closed, !showsSettings, !change.isActive else { return }
        countPanel = .open
    }

    /// A tap on the name changes chant (ChantSwitch), unless Settings is open.
    func changeChant() {
        guard !showsSettings else { return }
        change.tap()
    }

    /// A chant's picture: Aum's resting rim and its drops, or Shiva's painting.
    @ViewBuilder private func picture(_ chant: Chant, dropTop: Double, screen: CGSize, origin: UnitPoint) -> some View {
        switch chant {
        case .aumNamahShivaya:
            KindleSky {
                KindleLight.resting(since: Date().timeIntervalSince(change.restingSince), dropTop: dropTop,
                                    only: change.tappedDrop)
            }
        case .shivaShiva:
            let start = change.crownRevealAt
            ShivaBackdrop(framesPerSecond: start == nil ? 30 : 60) {
                let reveal = start.map {
                    ChantChange(since: Date().timeIntervalSince($0), size: screen, origin: origin, effect: .crown)
                        .kailashReveal
                }
                var light = KailashLight.startScreen
                light.gust = change.gustAge(at: Date())
                return .init(light: light, reveal: reveal)
            }
        }
    }

    /// The chant's name; while it changes, the old one breathing out and dissolving (its letters drifting apart into
    /// a blur) as the new one gathers in its place.
    private func title(change: Double, gather: Double, pour: Double) -> some View {
        let out = smoothstep(0, 1.65, change), into = smoothstep(0.65, ChantSwitch.titleGatheredAt, change)
        return ZStack {
            if let gone = self.change.leaving {
                MantraTitle(chant: gone, spread: 3 * out).blur(radius: 4.5 * out).opacity(1 - out)
            }
            MantraTitle(chant: session.chant, gather: gather, pour: pour, spread: 3 * (1 - into))
                .blur(radius: 4.5 * (1 - into)).opacity(into)
        }
    }

    /// How a control's words change as the wave reaches it: they cross over in its light.
    private func changing(at y: Double, wave: ChantChange) -> Animation {
        let pace = wave.effect.titlePace
        let offset = wave.arrival(atY: y) - wave.effect.titleDelay
        return .easeInOut(duration: 1.1 * pace).delay(max(offset - 0.3 * pace, 0))
    }

    /// Where the drop gathers, in the painting's image px: just beneath the title's foot.
    private func dropTop(screenHeight h: CGFloat) -> Double {
        let y = Double((titleBottom ?? h * 0.15) + Self.dripGap) / Double(h)
        return KindleRenderer.imageY(atScreenFraction: y, baseY: Stage.kindleY)
    }

}

/// The footer's link, Settings ⇄ Back: the one lifts and dissolves (its gear turning away) as the other gathers in its
/// place from below; going back, the same downward. Each is centred on its own, like the chant's name as it changes.
private struct SettingsLink: View {
    @Environment(\.ink) private var ink
    @ScaledMetric(relativeTo: .caption) private var iconSize = 18.0
    let open: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            HStack(spacing: 8) {
                ChantIcon(.settings, size: iconSize)
                    .rotationEffect(.degrees(open && !reduceMotion ? 90 : 0))
                Text("Settings")
            }
            .modifier(Dissolve(amount: open ? 1 : 0, rise: 10, spread: 0.08, blur: 3))
            .animation(SettingsMotion.link(open ? .going : .coming, reduceMotion: reduceMotion), value: open)
            HStack(spacing: 8) {
                ChantIcon(.chevronLeft, size: iconSize)
                    .offset(x: open || reduceMotion ? 0 : 8)
                Text("Back")
            }
            .modifier(Dissolve(amount: open ? 0 : 1, rise: -10, spread: 0.08, blur: 3))
            .animation(SettingsMotion.link(open ? .coming : .going, reduceMotion: reduceMotion), value: open)
        }
        .ink(Tokens.Typography.label)
        .foregroundStyle(ink.accent(Tokens.Emphasis.Accent.normal))
        .sensoryFeedback(.impact(flexibility: .soft, intensity: 0.45), trigger: open)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(open ? "Back" : "Settings")
    }
}

/// The Devanagari's foot on screen, for the thread of light the drops come down.
private struct TitleBottom: PreferenceKey {
    static let defaultValue: CGFloat? = nil
    static func reduce(value: inout CGFloat?, nextValue: () -> CGFloat?) { value = nextValue() ?? value }
}
