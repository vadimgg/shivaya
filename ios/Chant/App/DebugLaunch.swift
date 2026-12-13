#if DEBUG
import Foundation

/// The debug launch arguments, read in one place (`make sim AUTOSTART=…` passes some; HANDOFF §"Debug" lists them):
/// `-chant <name>`, `-loop [minutes]`, `-autostart <s>` (with `-mute`, `-paused`), `-freeze <s>`, `-closing <count>`,
/// `-settings`, `-settingsEvery <s>`, `-switchEvery <s>`, `-controls`, `-dim`, `-activityPreview`, and for the count
/// panel `-counts` (opens it 1.5 s in), then a beat apart: `-countsSelect <n>`, `-countsAdd <n>` (dials, then ✓),
/// `-countsAdding` (dials for a new count), `-countsChange` (dials changing the chosen one), `-countsChangeTo <n>`
/// (dials changing it to n, then saved), `-countsRemove`,
/// `-countsClose`, `-countsSwipe <pt>` (the reel held mid-swipe).
/// (Preferences such as `-chantAnimation firstFew` reach UserDefaults' argument domain directly.)
struct DebugLaunch {
    enum Flag: String {
        case mute, paused, controls, dim, settings, activityPreview, counts, countsAdding, countsChange, countsRemove
        case countsClose
    }

    static let current = DebugLaunch(arguments: ProcessInfo.processInfo.arguments)

    private let arguments: [String]

    func has(_ flag: Flag) -> Bool { arguments.contains("-" + flag.rawValue) }

    /// Whether `-name` was given, followed by a value or not.
    func has(_ name: String) -> Bool { arguments.contains("-" + name) }

    /// The word after `-name`, if any.
    func word(_ name: String) -> String? {
        guard let i = arguments.firstIndex(of: "-" + name), i + 1 < arguments.count else { return nil }
        return arguments[i + 1]
    }

    /// The number after `-name`, if any.
    func number(_ name: String) -> Double? { word(name).flatMap(Double.init) }
}
#endif
