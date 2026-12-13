import SwiftUI

private typealias Time = Tokens.Motion.Settings

/// How the start screen and its settings give way to each other. Everything flows one way: opening, the start
/// screen's lines lift and dissolve, the nearest the Settings button first (as the chant's name does when the chant
/// changes: drifting apart, blurring, fading), the settings' name gathers in the title's place and its rows rise
/// into place after it, one by one; closing runs back down, a little quicker. With Reduce Motion, only fades.
enum SettingsMotion {
    /// Which way a line, the veil or the footer's word is moving: into view, or out of it.
    enum Way { case coming, going }

    static let veil = Tokens.Color.Veil.settings
    /// After closing, how long before the settings layer has gone and can be let go.
    static let closed = Time.closed

    /// A line of the start screen: `order` steps along the way the motion travels. Coming back, it waits for the
    /// settings' name to clear the title's place, so the two names never stand over each other.
    static func startLine(order: Int, _ way: Way, reduceMotion: Bool) -> Animation {
        if reduceMotion { return .easeInOut(duration: Tokens.Motion.reducedFade) }
        return switch way {
        case .going: .easeInOut(duration: Time.startLineGoing).delay(Time.startLineGoingStagger * Double(order))
        case .coming: .smooth(duration: Time.startLineComing)
            .delay(Time.startLineComingDelay + Time.startLineComingStagger * Double(order))
        }
    }

    /// A line of the settings, `order` from the top: its name (0) gathers once the chant's name has nearly gone, its
    /// rows rise from just before that, one after another; going, all sink from the top down, the name first.
    static func settingsLine(order: Int, _ way: Way, reduceMotion: Bool) -> Animation {
        if reduceMotion { return .easeInOut(duration: Tokens.Motion.reducedFade) }
        return switch way {
        case .coming: .smooth(duration: Time.lineComing)
            .delay(order == 0 ? Time.nameComingDelay
                              : Time.rowsComingDelay + Time.rowsComingStagger * Double(order - 1))
        case .going: .easeInOut(duration: Time.lineGoing).delay(Time.lineGoingStagger * Double(order))
        }
    }

    static func veil(_ way: Way) -> Animation {
        .easeInOut(duration: Time.veil).delay(way == .coming ? 0 : Time.veilGoingDelay)
    }

    /// The footer's Settings ⇄ Back: the word going quickly, the word coming a moment later, so they don't cross.
    static func link(_ way: Way, reduceMotion: Bool) -> Animation {
        if reduceMotion { return .easeInOut(duration: Tokens.Motion.reducedFade) }
        return switch way {
        case .coming: .smooth(duration: Time.linkComing).delay(Time.linkComingDelay)
        case .going: .easeInOut(duration: Time.linkGoing)
        }
    }
}

/// Dissolves its content: at `amount` 1 it has drifted `rise` pt up (down if negative), spread a little, blurred
/// and faded away; at 0 it is in place. With Reduce Motion, it only fades.
struct Dissolve: ViewModifier {
    var amount: Double
    var rise: CGFloat
    var spread: CGFloat
    var blur: CGFloat
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(amount: Double, rise: CGFloat = 12, spread: CGFloat = 0.05, blur: CGFloat = 4) {
        self.amount = amount
        self.rise = rise
        self.spread = spread
        self.blur = blur
    }

    func body(content: Content) -> some View {
        let motion = reduceMotion ? 0 : amount
        content
            .scaleEffect(x: 1 + spread * motion, y: 1)
            .blur(radius: blur * motion)
            .offset(y: -rise * motion)
            .opacity(1 - amount)
    }
}

/// A line of the start screen giving way to the settings, or coming back: `fromButton` 0 for the line nearest the
/// Settings button (Begin), then upward to the title (2). They leave from the button up and return from the top down.
struct SettingsAway: ViewModifier {
    static let lines = 3
    let way: SettingsMotion.Way
    let fromButton: Int
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(_ way: SettingsMotion.Way, fromButton: Int) {
        self.way = way
        self.fromButton = fromButton
    }

    func body(content: Content) -> some View {
        let order = way == .going ? fromButton : Self.lines - 1 - fromButton
        content
            .modifier(Dissolve(amount: way == .going ? 1 : 0, rise: 14))
            .animation(SettingsMotion.startLine(order: order, way, reduceMotion: reduceMotion), value: way)
    }
}

/// A line of the settings rising into place from below, or sinking away: `order` from the top.
struct SettingsLine: ViewModifier {
    let way: SettingsMotion.Way
    let order: Int
    let spread: CGFloat
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(_ way: SettingsMotion.Way, order: Int, spread: CGFloat = 0) {
        self.way = way
        self.order = order
        self.spread = spread
    }

    func body(content: Content) -> some View {
        content
            .modifier(Dissolve(amount: way == .coming ? 0 : 1, rise: -16, spread: spread, blur: 3))
            .animation(SettingsMotion.settingsLine(order: order, way, reduceMotion: reduceMotion), value: way)
    }
}
