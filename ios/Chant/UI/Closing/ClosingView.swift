import SwiftUI

private typealias Style = Tokens.Typography.Closing
private typealias Emphasis = Tokens.Emphasis.Closing
private typealias Metrics = Tokens.Layout.Closing

/// The end: the linga at rest after the chant, only its golden rim in the darkness (no drops now), or Shiva's picture
/// beneath a veil, as full of light as the chant left it; the count and the time, "Shanti", and Return.
struct ClosingView: View {
    let result: ChantSession.Result
    let kailash: KailashChoreography
    let afterChant: ChantPreferences.AfterChant
    let returnHome: () -> Void
    @State private var shownAt = Date()

    private var palette: InkPalette { .of(result.chant) }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                if result.chant == .aumNamahShivaya {
                    KindleSky { KindleLight.resting(since: Date().timeIntervalSince(shownAt), drops: false) }
                        .ignoresSafeArea()
                } else {
                    ShivaBackdrop(veil: Tokens.Color.Veil.closingShiva) {
                        .init(light: kailash.light(at: result.seconds))
                    }
                }

                VStack(spacing: 0) {
                    // beneath the linga's word line; beneath Shiva, on the rock, not over him
                    let top = result.chant == .aumNamahShivaya ? Stage.Closing.aumTop : Stage.Closing.shivaTop
                    Spacer().frame(height: max(Stage.y(top, in: geo), 0))
                    Text("\(result.count)")
                        .ink(Style.count)
                        .foregroundStyle(palette.lightToAccent)
                        .shadow(color: palette.accent.opacity(Tokens.Emphasis.glow), radius: 16)
                    Text("\(Chant.roundUnit(for: result.count)) · \(formatMinutes(result.seconds))")
                        .ink(Tokens.Typography.soft)
                        .foregroundStyle(palette.light.opacity(Tokens.Emphasis.Text.soft))
                        .padding(.top, Metrics.summaryTop)
                    Text("SHANTI  ·  SHANTI  ·  SHANTI")
                        .ink(Tokens.Typography.wide)
                        .foregroundStyle(palette.accent.opacity(Emphasis.shanti))
                        .padding(.top, Metrics.shantiTop)
                    Text("शान्तिः शान्तिः शान्तिः")
                        .ink(Tokens.Typography.devanagari)
                        .foregroundStyle(palette.accent.opacity(Emphasis.shantiDevanagari))
                        .padding(.top, Metrics.devanagariTop)
                    Spacer(minLength: Metrics.spacerMin)
                    if afterChant == .meditationTimer { meditationTimer.padding(.bottom, Metrics.timerBottom) }
                    Button(action: returnHome) {
                        let style = CapsuleButtonStyle(textStyle: Tokens.Typography.button,
                                                      verticalPadding: Metrics.returnVertical,
                                                      horizontalPadding: Metrics.returnHorizontal,
                                                      tint: palette.accent.opacity(Tokens.Emphasis.Accent.secondary),
                                                      outline: palette.accent.opacity(Tokens.Emphasis.outline),
                                                      lineWidth: 0.7)
                        style.text("RETURN").modifier(style)
                    }
                    .buttonStyle(.plain)
                    .padding(.bottom, Metrics.returnBottom)
                }
                .frame(maxWidth: .infinity)
            }
        }
        .onAppear { shownAt = Date() }
    }

    private var meditationTimer: some View {
        TimelineView(.periodic(from: .now, by: 1)) { _ in
            let seconds = max(0, result.finishedAt.duration(to: ContinuousClock.now).components.seconds)
            let elapsed = Duration.seconds(seconds).formatted(.time(pattern: .hourMinuteSecond))
            // one quiet line, beneath the count rather than competing with it
            HStack(alignment: .firstTextBaseline, spacing: Metrics.timerSpacing) {
                Text(elapsed)
                    .ink(Tokens.Typography.smallNumber).monospacedDigit()
                    .foregroundStyle(palette.light.opacity(Tokens.Emphasis.Text.bright))
                Text("in meditation")
                    .ink(Tokens.Typography.soft)
                    .foregroundStyle(palette.light.opacity(Tokens.Emphasis.Text.quiet))
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Meditation time")
            .accessibilityValue(Duration.seconds(seconds).formatted(.units(allowed: [.hours, .minutes, .seconds])))
        }
    }
}
