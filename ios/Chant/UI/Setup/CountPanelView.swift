import SwiftUI

private typealias Metrics = Tokens.Layout.CountPanel
private typealias Time = Tokens.Motion.CountPanel

/// The count panel, drawn over the start screen with the chosen count at `center`, where the wheel showed it, its
/// name at `titleTop`, where the chant's name stood, and its actions above the footer (`footerTop`).
struct CountPanelView: View {
    @Bindable var session: ChantSession
    @Binding var panel: CountPanel
    let center: CGPoint
    let titleTop: CGFloat
    /// Where the footer's link begins: the actions stand just above it.
    let footerTop: CGFloat
    @Environment(\.ink) private var ink
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var fold = Fold.folded
    @State private var swipe: ReelSwipe?
    @State private var added = 0                      // counts added: each brings a pass of light through it
    @AccessibilityFocusState private var focused: SessionPlan.Target?

    /// Whether its lines have come out from the chosen count, or are folded into it (as it opens, and as it closes).
    private enum Fold { case folded, unfolded }

    static let reel = Reel(Tokens.Layout.CountPanel.reel)
    private static let actionsAbove = Metrics.actionsAbove   // from the footer to the middle of the actions' line

    /// The new count on the dials, while one is being set.
    private var draft: CountDraft? {
        if case .setting(let draft) = panel { return draft }
        return nil
    }

    private var isSetting: Bool { draft != nil }

    var body: some View {
        let choices = session.plan.choices
        let chosen = choices.firstIndex(of: session.plan.target) ?? 0
        let position = reelPosition(chosen: chosen, count: choices.count)
        ZStack {
            // a tap beside the counts steps back: from the dials to the list, from the list away
            Color.clear
                .contentShape(Rectangle())
                .ignoresSafeArea()
                .onTapGesture(perform: back)
                .accessibilityHidden(true)
            heading
            ZStack {
                ForEach(Array(choices.enumerated()), id: \.element) { i, choice in
                    row(choice, offset: Double(i) - position, chosen: i == chosen)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .mask(fadingEdges)
            shine
            actions
        }
        .simultaneousGesture(turning(choices, chosen: chosen))
        .accessibilityAddTraits(.isModal)
        .accessibilityAction(.escape, back)
        .onAppear {
            fold = .unfolded
            focused = session.plan.target
        }
        .onChange(of: panel) {
            if panel == .closing { fold = .folded }
        }
        #if DEBUG
        .task { await holdDebugSwipe(choices, chosen: chosen) }   // StartScreenDebug.swift
        #endif
    }

    // MARK: Pieces

    /// In the title's place: the measure, and beneath it what the chosen count comes to, as the reel turns and as a new
    /// count is set on the dials.
    private var heading: some View {
        let estimate = CountChoice.estimate(session, for: draft.map { .finite($0.value) })
        return VStack(spacing: Metrics.headingSpacing) {
            ScreenTitle(unit.uppercased())
                .modifier(SettingsLine(fold == .unfolded ? .coming : .going, order: 0, spread: 0.08))
            Text(estimate)
                .ink(Tokens.Typography.soft)
                .foregroundStyle(ink.light.opacity(Tokens.Emphasis.Text.quiet))
                .contentTransition(.numericText())
                .animation(.easeInOut(duration: Time.estimate), value: estimate)
                .accessibilityLabel(estimate.replacingOccurrences(of: "≈", with: "about"))
                .modifier(SettingsLine(fold == .unfolded ? .coming : .going, order: 1))
        }
        .padding(.top, titleTop)
        .frame(maxHeight: .infinity, alignment: .top)
        .allowsHitTesting(false)
    }

    /// A count `offset` places from the middle of the reel: large there (on dials while setting one), smaller and fainter
    /// the farther it is, out of sight while a new count is set.
    private func row(_ choice: SessionPlan.Target, offset: Double, chosen: Bool) -> some View {
        let distance = abs(offset)
        let others = fold == .unfolded && !isSetting
        let travel: CGFloat = reduceMotion || fold == .unfolded ? 1 : 0
        return ZStack {
            if chosen, let draft {
                DigitDials(draft: draft, set: setDial).transition(.opacity)
            } else {
                number(choice).transition(.opacity)
            }
        }
        .scaleEffect(Self.reel.scale(offset))
        .opacity(others ? Self.reel.opacity(offset) : chosen ? 1 : 0)
        .offset(y: Self.reel.position(offset) * travel)
        .animation(CountPanelMotion.row(order: Int(distance.rounded()), unfolding: fold == .unfolded,
                                        reduceMotion: reduceMotion), value: fold)
        .allowsHitTesting(chosen || others)
        .onTapGesture {
            if !chosen { choose(choice) } else if !isSetting { startChanging(choice) }
        }
        .accessibilityElement(children: chosen && isSetting ? .contain : .ignore)
        .accessibilityLabel(chosen ? "\(choice.text) \(unit), chosen" : choice.text)
        .accessibilityHint(chosen ? (choice == .loop ? "Closes the counts" : "Changes it") : "Chooses it")
        .accessibilityAddTraits(.isButton)
        .accessibilityFocused($focused, equals: choice)
        .transition(.modifier(active: Dissolve(amount: 1, rise: 0, spread: 0.12, blur: 6),
                              identity: Dissolve(amount: 0, rise: 0, spread: 0.12, blur: 6)))
        .position(center)
    }

    /// A count as the wheel draws its chosen one at rest, so the hand-over between them can't be seen.
    private func number(_ choice: SessionPlan.Target) -> some View {
        CountNumeral(choice.text)
    }

    /// A band of light passing down through a count as it is added and takes its place.
    private var shine: some View {
        let text = Text(session.plan.target.text).ink(Tokens.Typography.countNumeral)
        return text.hidden()
            .keyframeAnimator(initialValue: 1.0, trigger: added) { content, at in
                content.overlay(LightBand(text: text, at: at))
            } keyframes: { _ in
                LinearKeyframe(0, duration: Time.shineGathers)
                CubicKeyframe(1, duration: Time.shinePasses)
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .position(center)
    }

    /// The panel's two actions, one quiet line of carved capitals above the footer: remove the chosen count and add
    /// one; on the dials, cancel and add (or save a change).
    private var actions: some View {
        let removing = draft == nil
        let saving = draft.map { $0.purpose != .adding } ?? false
        return HStack(spacing: Metrics.actionSpacing) {
            WordButton(removing ? "REMOVE" : "CANCEL", action: removing ? remove : back)
                .disabled(removing && !session.plan.canRemoveChoice)
                .accessibilityLabel(removing ? "Remove \(session.plan.target.text)" : "Cancel")
            Circle().fill(ink.accent(Tokens.Emphasis.faint)).frame(width: 2.5, height: 2.5)
                .accessibilityHidden(true)
            WordButton(saving ? "SAVE" : "ADD", action: removing ? startAdding : confirmSetting)
                .disabled(draft.map { !session.plan.measure.range.contains($0.value) } ?? false)
                .accessibilityLabel(draft.map { saving ? "Save \($0.value)" : "Add \($0.value)" } ?? "Add a count")
        }
        .opacity(fold == .unfolded ? 1 : 0)
        .animation(CountPanelMotion.buttons(showing: fold == .unfolded, reduceMotion: reduceMotion), value: fold)
        .position(x: center.x, y: footerTop - Self.actionsAbove)
    }

    /// The counts fade out toward the panel's name, and just above its actions.
    private var fadingEdges: some View {
        GeometryReader { space in
            let foot = (footerTop - 2 * Self.actionsAbove) / max(space.size.height, 1)
            LinearGradient(stops: [
                .init(color: .clear, location: 0.12), .init(color: .black, location: 0.26),
                .init(color: .black, location: foot - 0.1), .init(color: .clear, location: foot),
            ], startPoint: .top, endPoint: .bottom)
        }
    }

    private var unit: String { session.plan.measure.name }

    // MARK: What it does

    /// Where the reel stands, in places: the chosen count, or under the finger while it turns (a little past either
    /// end, as it gives).
    private func reelPosition(chosen: Int, count: Int) -> Double {
        guard let swipe else { return Double(chosen) }
        let position = swipe.position(on: Self.reel)
        return min(max(position, -0.35), Double(count - 1) + 0.35)
    }

    /// The reel turns under the finger, anywhere on the panel. The count passing the middle is chosen as it does (a
    /// tick each), and on letting go it settles on the nearest, carried a little by the swipe's speed.
    private func turning(_ choices: [SessionPlan.Target], chosen: Int) -> some Gesture {
        Self.reel.drag($swipe, minimumDistance: 8, start: { panel == .open ? Double(chosen) : nil },
                       moved: { _ in choosePassing(choices, chosen: chosen) },
                       ended: { carried in
                           guard panel == .open else { return }
                           withAnimation(CountPanelMotion.glide) {
                               session.plan.target = choices[nearest(carried, count: choices.count)]
                               swipe = nil
                           }
                       })
    }

    /// The reel `distance` pt into a swipe begun at `chosen` (as a drag turns it), choosing the count passing the
    /// middle.
    func turn(by distance: CGFloat, _ choices: [SessionPlan.Target], chosen: Int) {
        guard panel == .open else { return }
        if swipe == nil { swipe = ReelSwipe(from: Double(chosen)) }
        swipe?.distance = distance
        choosePassing(choices, chosen: chosen)
    }

    /// Chooses the count passing the middle as the reel turns, while the panel is open.
    private func choosePassing(_ choices: [SessionPlan.Target], chosen: Int) {
        guard panel == .open else { return }
        let passing = nearest(reelPosition(chosen: chosen, count: choices.count), count: choices.count)
        if choices[passing] != session.plan.target { session.plan.target = choices[passing] }
    }

    private func nearest(_ position: Double, count: Int) -> Int {
        min(max(Int(position.rounded()), 0), count - 1)
    }

    private func back() {
        withAnimation(CountPanelMotion.dials) { panel.back() }
    }

    private func choose(_ choice: SessionPlan.Target) {
        withAnimation(CountPanelMotion.glide) { session.plan.target = choice }
    }

    private func remove() {
        withAnimation(CountPanelMotion.glide) { session.plan.removeChoice() }
    }

    /// Dials for a new count begin at the chosen one (the largest, when the loop is chosen).
    private func startAdding() {
        let from = session.plan.target.count ?? session.plan.choices.compactMap(\.count).last ?? 1
        withAnimation(CountPanelMotion.dials) {
            panel = .setting(CountDraft(from: from, places: session.plan.measure.places, for: .adding))
        }
    }

    /// A tap on the chosen count turns its own digits into dials to change it (the loop has none: it closes).
    private func startChanging(_ choice: SessionPlan.Target) {
        guard let count = choice.count else { return back() }
        withAnimation(CountPanelMotion.dials) {
            panel = .setting(CountDraft(from: count, places: session.plan.measure.places, for: .changing(count)))
        }
    }

    private func setDial(_ dial: Int, to digit: Int) {
        guard case .setting(var draft) = panel else { return }
        draft.set(dial, to: digit)
        panel = .setting(draft)
    }

    /// Adds the count set on the dials, or puts it in place of the one being changed, in its order among the others
    /// (choosing it, if it is offered already), and a pass of light goes through it.
    private func confirmSetting() {
        guard let draft, session.plan.measure.range.contains(draft.value) else { return }
        withAnimation(CountPanelMotion.glide) {
            switch draft.purpose {
            case .adding: session.plan.addChoice(draft.value)
            case .changing(let count): session.plan.changeChoice(count, to: draft.value)
            }
            panel = .open
        }
        added += 1
    }
}
