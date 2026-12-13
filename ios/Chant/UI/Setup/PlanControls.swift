import SwiftUI

private typealias Emphasis = Tokens.Emphasis.Setup
private typealias Metrics = Tokens.Layout.Setup

// The start screen's controls, for either chant: how long to chant (CountChoice) and Begin (BeginButton). Each can be
// lit by the light passing over the screen (`Lit`: Aum's landing drops, Shiva's gusts, the changing wave), and each
// takes the start screen's tones from the environment as they ease from one chant's to the other's.

/// The chosen count (rounds, minutes, or continuous playback), what it comes to, and the measures to switch between.
/// A tap on the chosen count opens the count panel (`openCounts`), which then shows it (`focus`).
struct CountChoice: View {
    @Bindable var session: ChantSession
    var number = Lit()
    var words = Lit()
    var focus = ValueWheel<SessionPlan.Target>.Focus.wheel
    var openCounts: () -> Void = {}
    @Environment(\.ink) private var ink

    var body: some View {
        let estimateText = Text(Self.estimate(session)).ink(Tokens.Typography.soft)
        let unit = session.plan.measure.name.capitalized
        return VStack(spacing: 0) {
            ZStack {                                              // the old and new wheels overlap as they cross
                ValueWheel(values: session.plan.choices, selection: $session.plan.target, accessibilityName: unit,
                           lit: number, focus: focus, onTapChosen: openCounts) { $0.text }
                .id("\(session.plan.measure)-\(session.chant)")
                .transition(.opacity)
            }
            // the words beneath give way while the count panel has the count (its own heading says what it comes to)
            VStack(spacing: 0) {
                estimateText
                    .foregroundStyle(ink.light.opacity(Tokens.Emphasis.Text.quiet + 0.2 * words.glow))
                    .contentTransition(.numericText())
                    .overlay(LightBand(text: estimateText, at: words.pass))
                    .shadow(color: ink.accent(0.3 * words.glow), radius: 7)
                measures(words: words, unit: unit)
            }
            .modifier(SettingsAway(focus == .panel ? .going : .coming, fromButton: 1))
        }
    }

    private func measures(words: Lit, unit: String) -> some View {
        Group {
            if session.preferences.lengthOptions == .roundsOrMinutes {
                HStack(spacing: Metrics.measureSpacing) {
                    ZStack(alignment: .trailing) {
                        measureWidth
                        measure(.rounds, lit: words)
                    }
                    Circle().fill(ink.accent(Tokens.Emphasis.faint + 0.4 * words.glow)).frame(width: 2.5, height: 2.5)
                        .accessibilityHidden(true)
                    ZStack(alignment: .leading) {
                        measureWidth
                        measure(.minutes, lit: words)
                    }
                }
            } else {
                measureLabel(unit.uppercased(), selected: true, lit: words)
            }
        }
        .padding(.top, Metrics.measuresTop)
    }

    /// What the plan (or `target`, in its measure) comes to: about how long, in rounds; about how many rounds, in
    /// minutes; or that it plays until stopped.
    static func estimate(_ session: ChantSession, for target: SessionPlan.Target? = nil) -> String {
        let target = target ?? session.plan.target
        guard target != .loop else { return "plays until you stop" }
        guard let limit = session.limit(for: target) else { return "" }
        switch session.plan.measure {
        case .rounds: return "≈ " + formatMinutes(limit.endTime)
        case .minutes: return "≈ \(limit.count) \(Chant.roundUnit(for: limit.count))"
        }
    }

    /// Gives each side the width of the wider label so the divider stays centered.
    private var measureWidth: some View {
        label("MINUTES").padding(.vertical, Metrics.measureVertical).padding(.horizontal, Metrics.measureHorizontal)
            .hidden()
    }

    private func label(_ title: String) -> Text { Text(title).ink(Tokens.Typography.words) }

    private func measure(_ measure: SessionPlan.Measure, lit: Lit) -> some View {
        let sel = session.plan.measure == measure
        return Button {
            withAnimation(.easeInOut(duration: Tokens.Motion.Setup.measure)) { session.plan.measure = measure }
        } label: {
            measureLabel(measure.name.uppercased(), selected: sel, lit: lit)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(sel ? .isSelected : [])
    }

    private func measureLabel(_ title: String, selected: Bool, lit: Lit) -> some View {
        let text = label(title)
        return text
            .foregroundStyle(ink.accent((selected ? Tokens.Emphasis.Accent.strong : Emphasis.measureOther)
                                         + 0.15 * lit.glow))
            .contentTransition(.interpolate)
            .overlay(LightBand(text: text, at: lit.pass))
            .shadow(color: ink.accent(0.25 * lit.glow), radius: 6)
            .padding(.vertical, Metrics.measureVertical).padding(.horizontal, Metrics.measureHorizontal)
            .contentShape(Rectangle())
    }

}

/// Begin, and its light when a landing's light reaches it: two lights set off round its outline from the top at the
/// pace the light arrived (~320 pt/s), slowing smoothly to rest as they meet at the bottom (1.5 s); as they settle it
/// fills with a faint warm glow and a shine passes across the word; then it settles.
struct BeginButton: View {
    var lit = Lit()
    let action: () -> Void
    @Environment(\.ink) private var ink

    var body: some View {
        let u = lit.pass * 0.75 / 1.5                             // time through the run, 0 … 1
        let ring = 1 - pow(1 - min(max(u, 0), 1), 2.2)            // where the lights are: quick, easing to rest
        let shown = u > 0 && u < 1.05 ? smoothstep(0.0, 0.06, u) * (1 - smoothstep(0.8, 1.05, u)) : 0
        let warm = smoothstep(0.0, 0.1, u) * (1 - smoothstep(0.95, 1.7, u))
        let filled = smoothstep(0.5, 0.78, u) * (1 - smoothstep(0.95, 1.65, u))
        let style = CapsuleButtonStyle(textStyle: Tokens.Typography.button, verticalPadding: Metrics.beginVertical,
                                       horizontalPadding: Metrics.beginHorizontal,
                                       tint: ink.accent(Tokens.Emphasis.Accent.strong + 0.1 * warm),
                                       outline: ink.accent(Tokens.Emphasis.outline + 0.2 * warm),
                                       lineWidth: 0.6 + 0.15 * warm, fill: ink.accent(0.09 * filled))
        let text = style.text("BEGIN")
        return Button(action: action) {
            text
                .overlay(LightBand(text: text, at: (u - 0.55) / 0.5, sweep: .across))
                .modifier(style)
                .overlay(RingRun(at: ring, alpha: shown))
                .shadow(color: ink.accent(Emphasis.beginGlow + 0.18 * warm + 0.15 * filled), radius: 14 + 6 * warm)
        }
        .buttonStyle(.plain)
    }
}

extension View {
    /// A light tick as the plan changes.
    func planFeedback(_ session: ChantSession) -> some View {
        sensoryFeedback(.selection, trigger: PlanChoice(measure: session.plan.measure, target: session.plan.target))
    }
}

/// The plan as one value, so changing the measure (which also changes the target shown) ticks once.
private struct PlanChoice: Equatable {
    let measure: SessionPlan.Measure
    let target: SessionPlan.Target
}
