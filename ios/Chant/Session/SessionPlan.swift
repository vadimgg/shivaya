import Foundation

/// The start screen's plan: the chant, how its length is measured and how much, and the counts offered for each
/// measure. A value worked out from what is saved and what the listener picked (ChantSession.plan), changed here and
/// saved back, so it can be tested apart from the session's phases. Android's SessionPlan has the same role.
struct SessionPlan: Equatable {
    /// How a session's length is chosen: in rounds, or in minutes.
    enum Measure: String {
        case rounds, minutes

        /// The counts a listener can add: up to 9,999 rounds, or 999 minutes.
        var range: ClosedRange<Int> {
            switch self {
            case .rounds: 1...9999
            case .minutes: 1...999
            }
        }

        /// Digits enough for its largest count.
        var places: Int { String(range.upperBound).count }

        /// Its name, in lower case: "rounds", "minutes" (capitalised or in capitals where it's shown so).
        var name: String {
            switch self {
            case .rounds: "rounds"
            case .minutes: "minutes"
            }
        }

        /// The count offered when none has been chosen yet.
        var defaultTarget: Target {
            switch self {
            case .rounds: .finite(108)
            case .minutes: .finite(15)
            }
        }
    }

    /// How many rounds or minutes, or the loop played until stopped.
    enum Target: Hashable {
        case finite(Int)
        case loop

        var count: Int? {
            if case .finite(let count) = self { return count }
            return nil
        }

        /// As the counts show it: "108", or "∞" for the loop.
        var text: String {
            switch self {
            case .finite(let count): "\(count)"
            case .loop: "∞"
            }
        }
    }

    /// What a finite target comes to in the recording: its rounds, when the session ends and when its fade begins.
    struct Limit {
        let count: Int
        let endTime: Double
        let fadeAt: Double
    }

    var chant: Chant
    /// The measure picked on the start screen; Settings' length options may allow only one (`measure`).
    var pickedMeasure: Measure
    /// Settings → Length: which measures the start screen offers.
    let lengthOptions: ChantPreferences.LengthOptions
    /// The count chosen for each chant in each measure ("aumNamahShivaya.rounds": 108), 0 for the loop.
    var chosenCounts: [String: Int]
    /// The counts offered for each measure, in order.
    var lists: [Measure: [Int]]

    /// The measure picked, or the only one Settings offers.
    var measure: Measure {
        get {
            switch lengthOptions {
            case .roundsOrMinutes: pickedMeasure
            case .rounds: .rounds
            case .minutes: .minutes
            }
        }
        set { pickedMeasure = newValue }
    }

    /// The chant's target in the current measure: as chosen, or the measure's default.
    var target: Target {
        get {
            guard let saved = chosenCounts[targetKey] else { return measure.defaultTarget }
            if saved == 0 { return .loop }
            return measure.range.contains(saved) ? .finite(saved) : measure.defaultTarget
        }
        set { chosenCounts[targetKey] = newValue.count ?? 0 }
    }

    private var targetKey: String { "\(chant.rawValue).\(measure)" }

    private var counts: [Int] {
        get { lists[measure] ?? [] }
        set { lists[measure] = newValue }
    }

    /// The counts offered for the current measure, in order, then the loop. The chant's target is among them even if
    /// it has been taken off the list since (while it was the other chant's choice, say).
    var choices: [Target] {
        var counts = counts
        if let count = target.count, !counts.contains(count) {
            counts.append(count)
            counts.sort()
        }
        return counts.map(Target.finite) + [.loop]
    }

    /// Offers `count` among the current measure's counts, in its place, and chooses it.
    mutating func addChoice(_ count: Int) {
        guard measure.range.contains(count) else { return }
        if !counts.contains(count) {
            counts = (counts + [count]).sorted()
        }
        target = .finite(count)
    }

    /// Puts `count` in place of `old` among the current measure's counts, in its order, and chooses it.
    mutating func changeChoice(_ old: Int, to count: Int) {
        guard measure.range.contains(count) else { return }
        var changed = counts.filter { $0 != old }
        if !changed.contains(count) {
            changed.append(count)
            changed.sort()
        }
        counts = changed
        target = .finite(count)
    }

    /// Whether the chosen count can be taken off the list: a count (not the loop), with another left after it.
    var canRemoveChoice: Bool {
        guard let count = target.count else { return false }
        return counts.contains { $0 != count }
    }

    /// Takes the chosen count off the list and chooses the one that takes its place: the next larger, else the next
    /// smaller.
    mutating func removeChoice() {
        guard canRemoveChoice, let count = target.count else { return }
        let remaining = counts.filter { $0 != count }
        counts = remaining
        if let next = remaining.first(where: { $0 > count }) ?? remaining.last { target = .finite(next) }
    }

    /// What `target` would come to in the chant's `timeline`, in the current measure: its rounds, length and fade
    /// (nil for the loop, and for a count out of the measure's range).
    func limit(for target: Target, in timeline: ChantTimeline) -> Limit? {
        guard case let .finite(value) = target, measure.range.contains(value) else { return nil }
        let count = switch measure {
        case .rounds: timeline.clamp(value)
        case .minutes: timeline.count(forSeconds: Double(value) * 60)
        }
        return Limit(count: count, endTime: timeline.duration(count: count), fadeAt: timeline.fadeStart(count: count))
    }
}
