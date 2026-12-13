import SwiftUI
import UIKit

private typealias Style = Tokens.Typography.Settings
private typealias Emphasis = Tokens.Emphasis.Settings
private typealias Metrics = Tokens.Layout.Settings

/// The settings layer over the start screen: let go while hidden, shown, or closing (its lines going) until it is
/// let go a moment later (SettingsMotion.closed).
enum SettingsOverlay: ClosingOverlay {
    case hidden, shown, closing

    /// Which way its lines are moving.
    var way: SettingsMotion.Way { self == .shown ? .coming : .going }

    var isClosing: Bool { self == .closing }
    static let gone = SettingsOverlay.hidden
    static let closingTime = SettingsMotion.closed
}

/// The settings layer shares the setup screen's title line, palette, and artwork. Its rows read as plain sentences
/// (Cormorant Medium); Cinzel's capitals are kept for the screen's name and the two section names.
struct SettingsView: View {
    @Environment(\.ink) private var ink
    @Bindable var preferences: ChantPreferences
    let reminder: ChantReminder
    /// Shown or closing: its lines come and go one after another (SettingsMotion).
    let overlay: SettingsOverlay
    let titleTop: CGFloat
    let footerHeight: CGFloat
    let close: () -> Void
    /// Where its lines are going: away until it appears, so they unfold; then following the overlay.
    @State private var way = SettingsMotion.Way.going
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL
    @AccessibilityFocusState private var titleFocused: Bool
    @AccessibilityFocusState private var focusedMenu: Menu?
    @ScaledMetric(relativeTo: .caption) private var menuIconSize = 15.0
    @State private var menu: Menu?
    @State private var timeEditor = TimeEditor.closed

    private enum Menu: Hashable { case length, visuals }
    /// The reminder's time editor: closed, or open beneath its row.
    private enum TimeEditor { case closed, open }
    private struct MenuBounds: PreferenceKey {
        static var defaultValue: [Menu: Anchor<CGRect>] { [:] }
        static func reduce(value: inout [Menu: Anchor<CGRect>], nextValue: () -> [Menu: Anchor<CGRect>]) {
            value.merge(nextValue(), uniquingKeysWith: { _, latest in latest })
        }
    }

    /// How long the visuals play before the screen settles into stillness: the choices offered.
    private static let visualRounds = [1, 3, 9, 27]
    /// The lines that come in one after another, top to bottom: the name, then the sections and their rows.
    private enum Line: Int { case name, session, length, visuals, timer, reminder, daily, reminderMore }

    var body: some View {
        VStack(spacing: 0) {
            ScreenTitle("Settings")
                .accessibilityFocused($titleFocused)
                .padding(.top, titleTop)
                .padding(.bottom, Metrics.titleBottom)
                .modifier(line(.name, spread: 0.08))

            ScrollView {
                VStack(alignment: .leading, spacing: Metrics.sectionSpacing) {
                    group("Session", .session) {
                        lengthRow.modifier(line(.length))
                        visualsRow.modifier(line(.visuals))
                        row {
                            Toggle(isOn: Binding(get: { preferences.afterChant == .meditationTimer },
                                                 set: { preferences.afterChant = $0 ? .meditationTimer : .shanti })) {
                                titled("Meditation timer", caption: "Counts up after the chant ends.")
                            }
                            .accessibilityIdentifier("settings-meditation-timer")
                        }
                        .modifier(line(.timer))
                    }
                    group("Reminder", .reminder) {
                        reminderRows
                    }
                }
                .frame(maxWidth: 420)
                .padding(.horizontal, 30)
                .padding(.vertical, 4)
                .frame(maxWidth: .infinity)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
        .padding(.bottom, footerHeight)
        .accessibilityHidden(menu != nil)
        .overlayPreferenceValue(MenuBounds.self) { bounds in
            if let menu, let anchor = bounds[menu] {
                GeometryReader { proxy in
                    choiceOverlay(menu, at: proxy[anchor], in: proxy.size)
                }
            }
        }
        .tint(ink.accent)
        .toggleStyle(InkToggleStyle())
        .sensoryFeedback(.selection, trigger: preferences.visuals)
        .accessibilityAction(.escape) {
            if menu != nil { dismissMenu() } else { close() }
        }
        .onAppear {
            way = overlay.way
            titleFocused = true
        }
        .onChange(of: overlay) {
            way = overlay.way
            if overlay != .shown {
                menu = nil
                timeEditor = .closed
            }
        }
        .onChange(of: reminder.shown) {
            if reminder.shown.minute == nil { timeEditor = .closed }
        }
        .task(id: scenePhase) {
            if scenePhase == .active { reminder.refresh() }
        }
        .alert("Reminder", isPresented: Binding(get: { reminder.failure != nil },
                                                set: { if !$0 { reminder.failure = nil } })) {
            Button("OK", role: .cancel) { reminder.failure = nil }
        } message: { Text(reminder.failure?.message ?? "") }
    }

    // MARK: Session

    /// Which measures the start screen offers beneath its number.
    private var lengthRow: some View {
        settingMenu(.length, "Length", value: preferences.lengthOptions.title)
        .accessibilityIdentifier("settings-duration")
    }

    /// The choices offered, in the session's own words: throughout, for the first few rounds, or off.
    private var visualsChoices: [ChantPreferences.Visuals] {
        var rounds = Self.visualRounds
        // An earlier setting of another number stays on the list.
        if case .first(let n) = preferences.visuals, !rounds.contains(n) {
            rounds.append(n)
            rounds.sort()
        }
        return [.throughout] + rounds.map { .first(rounds: $0) } + [.off]
    }

    private var visualsCaption: String? {
        switch preferences.visuals {
        case .throughout: nil
        case .first: "Then the screen settles into stillness."
        case .off: "The picture stays still."
        }
    }

    private var visualsRow: some View {
        settingMenu(.visuals, "Visuals", value: preferences.visuals.title, caption: visualsCaption)
        .accessibilityIdentifier("settings-animation")
    }

    // MARK: Reminder

    @ViewBuilder private var reminderRows: some View {
        row {
            Toggle(isOn: Binding(get: { reminder.shown.minute != nil },
                                 set: { $0 ? reminder.turnOn() : reminder.turnOff() })) {
                titled("Daily reminder")
            }
            .disabled(reminder.shown == .blocked)
            .accessibilityIdentifier("settings-reminder")
        }
        .modifier(line(.daily))
        Group {
            reminderMore
        }
        .modifier(line(.reminderMore))
    }

    /// Beneath the reminder: its time when it is on, or the way to the system's settings when notifications are off.
    @ViewBuilder private var reminderMore: some View {
        if reminder.shown == .blocked {
            VStack(alignment: .leading, spacing: Metrics.captionSpacing) {
                caption("Notifications are off for this app.")
                Button {
                    if let url = URL(string: UIApplication.openNotificationSettingsURLString) { openURL(url) }
                } label: {
                    Text("Open notification settings")
                        .ink(Style.link).foregroundStyle(ink.accent)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            .padding(.top, Metrics.reminderTop)
        }
        if let minute = reminder.shown.minute {
            VStack(spacing: 0) {
                row {
                    Button {
                        withAnimation(.easeInOut(duration: Tokens.Motion.Settings.toggle)) {
                            timeEditor = timeEditor == .open ? .closed : .open
                        }
                    } label: {
                        settingLabel("Time", value: ReminderTimeEditor.display(minute))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Time")
                    .accessibilityValue(ReminderTimeEditor.display(minute))
                    .accessibilityAddTraits(timeEditor == .open ? .isSelected : [])
                    .accessibilityIdentifier("settings-reminder-time")
                }
                if timeEditor == .open {
                    ReminderTimeEditor(minute: minute, set: reminder.remind)
                        .transition(.opacity)
                }
            }
            .transition(.opacity)
        }
    }

    // MARK: Pieces

    private func settingMenu(_ field: Menu, _ title: String, value: String, caption: String? = nil) -> some View {
        row {
            Button { menu = field } label: {
                settingLabel(title, value: value, caption: caption)
                    .anchorPreference(key: MenuBounds.self, value: .bounds) { [field: $0] }
            }
            .buttonStyle(.plain)
            .accessibilityLabel(title)
            .accessibilityValue(value)
            .accessibilityFocused($focusedMenu, equals: field)
        }
    }

    private func settingLabel(_ title: String, value: String, caption: String? = nil) -> some View {
        HStack(spacing: 8) {
            titled(title, caption: caption)
            Spacer(minLength: 8)
            Text(value).ink(Tokens.Typography.soft).foregroundStyle(ink.accent)
                .multilineTextAlignment(.trailing)
            ChantIcon(.unfoldMore, size: menuIconSize)
                .foregroundStyle(ink.accent(Tokens.Emphasis.Accent.secondary))
        }
        .frame(minHeight: 44)
        .contentShape(Rectangle())
    }

    private func dismissMenu() {
        let dismissed = menu
        menu = nil
        focusedMenu = dismissed
    }

    private func choiceOverlay(_ field: Menu, at row: CGRect, in size: CGSize) -> some View {
        let bottom = size.height - footerHeight
        let down = bottom - row.minY
        let up = row.maxY
        let opensDown = down >= up
        return ZStack(alignment: opensDown ? .topTrailing : .bottomTrailing) {
            Color.clear.contentShape(Rectangle())
                .onTapGesture(perform: dismissMenu)
                .accessibilityHidden(true)
            choices(for: field)
                .frame(maxWidth: max(1, row.width), maxHeight: max(1, opensDown ? down : up),
                       alignment: opensDown ? .topTrailing : .bottomTrailing)
                .padding(.trailing, max(0, size.width - row.maxX))
                .padding(opensDown ? .top : .bottom, opensDown ? row.minY : size.height - row.maxY)
        }
    }

    @ViewBuilder private func choices(for field: Menu) -> some View {
        switch field {
        case .length:
            ChoicesPanel(title: "Length", choices: ChantPreferences.LengthOptions.allCases,
                         selection: preferences.lengthOptions, name: { $0.title }, close: dismissMenu) {
                preferences.lengthOptions = $0
                dismissMenu()
            }
        case .visuals:
            ChoicesPanel(title: "Visuals", choices: visualsChoices,
                         selection: preferences.visuals, name: { $0.title }, close: dismissMenu) {
                preferences.visuals = $0
                dismissMenu()
            }
        }
    }

    private func group<Content: View>(_ title: String, _ order: Line, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title).ink(Tokens.Typography.label)
                .foregroundStyle(ink.accent(Tokens.Emphasis.Accent.normal))
                .accessibilityAddTraits(.isHeader)
                .padding(.bottom, Metrics.sectionBottom)
                .modifier(line(order))
            content()
        }
    }

    /// One of the lines coming in, or going, in its turn.
    private func line(_ l: Line, spread: CGFloat = 0) -> SettingsLine {
        SettingsLine(way, order: l.rawValue, spread: spread)
    }

    private func row<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        content()
            .frame(minHeight: Metrics.rowMinHeight)
            .padding(.vertical, Metrics.rowVertical)
            .overlay(alignment: .bottom) { Rectangle().fill(ink.accent(Emphasis.rule)).frame(height: 0.5) }
    }

    /// A row's name, and beneath it, when it needs one, a line saying what it does.
    private func titled(_ title: String, caption text: String? = nil) -> some View {
        VStack(alignment: .leading, spacing: Metrics.captionSpacing) {
            Text(title).ink(Style.rowTitle).foregroundStyle(ink.light)
                .fixedSize(horizontal: false, vertical: true)
            if let text { caption(text) }
        }
    }

    private func caption(_ text: String) -> some View {
        Text(text).ink(Tokens.Typography.caption).foregroundStyle(ink.light.opacity(Tokens.Emphasis.Text.quiet))
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// A switch drawn in the chant's ink: a hairline track, its knob dim at rest and lit when on, in place of the
/// system's bright white knob, which outshone everything else on the dark. The whole row takes the tap.
private struct InkToggleStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button {
            withAnimation(.easeInOut(duration: Tokens.Motion.Settings.toggle)) { configuration.isOn.toggle() }
        } label: {
            HStack(spacing: 12) {
                configuration.label
                Spacer(minLength: 8)
                InkSwitch(isOn: configuration.isOn)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(.isToggle)
        .accessibilityValue(configuration.isOn ? "On" : "Off")
    }
}

private struct InkSwitch: View {
    @Environment(\.ink) private var ink
    let isOn: Bool
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        Capsule()
            .fill(ink.accent(isOn ? Emphasis.switchOnFill : 0))
            .overlay(Capsule().stroke(ink.accent(isOn ? Emphasis.switchOnStroke : Emphasis.switchOffStroke),
                                      lineWidth: 0.8))
            .frame(width: 48, height: 28)
            .overlay(alignment: isOn ? .trailing : .leading) {
                Circle()
                    .fill(isOn ? AnyShapeStyle(ink.lightToAccent) : AnyShapeStyle(ink.accent(Emphasis.switchOffKnob)))
                    .frame(width: 20, height: 20)
                    .shadow(color: ink.accent(isOn ? Emphasis.switchKnobGlow : 0), radius: 6)
                    .padding(4)
            }
            .opacity(isEnabled ? 1 : Emphasis.switchDisabled)
            .accessibilityHidden(true)
    }
}

private extension ChantPreferences.Visuals {
    /// In the session's own words: "Throughout", "For 3 rounds", "Off".
    var title: String {
        switch self {
        case .throughout: "Throughout"
        case .first(let n): "For \(n) \(Chant.roundUnit(for: n))"
        case .off: "Off"
        }
    }
}
