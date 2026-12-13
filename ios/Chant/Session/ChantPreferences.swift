import Foundation
import Observation

/// The listener's settings and the start screen's choices (the measure last picked), kept in UserDefaults
/// under the keys earlier versions used (so launch arguments such as
/// `-chantAnimation firstFew -animatedRepetitions 3 -showsPostChantTimer YES` still set them).
@MainActor
@Observable
final class ChantPreferences {
    /// Which measures the start screen offers beneath its number.
    enum LengthOptions: String, CaseIterable {
        case roundsOrMinutes = "both", rounds = "count", minutes

        var title: String {
            switch self {
            case .roundsOrMinutes: "Rounds or minutes"
            case .rounds: "Rounds"
            case .minutes: "Minutes"
            }
        }
    }

    /// How long the session's visuals play: throughout, for its first few rounds (then it settles into stillness),
    /// or not at all (the picture stays still).
    enum Visuals: Hashable {
        case throughout
        case first(rounds: Int)
        case off
    }

    /// What follows the chant on the closing screen and the lock screen: "Shanti", or a meditation timer counting up.
    enum AfterChant {
        case shanti, meditationTimer
    }

    static let visualRounds = 1...999
    /// The counts the start screen offers at first; the listener adds to and takes from them (CountPanel). Rounds
    /// follow the mala: 11 (the Rudras, Shiva's eleven forms), 21, a quarter mala (27), a half (54), a full mala
    /// (108), two (216), and 1,008 (the names of the Shiva Sahasranama).
    static let defaultChoices: [SessionPlan.Measure: [Int]] = [
        .rounds: [11, 21, 27, 54, 108, 216, 1008],
        .minutes: [5, 10, 15, 20, 30, 45, 60, 90, 120],
    ]

    private enum Key: String {
        case pickedMeasure = "mode"
        case lengthOptions = "durationOptions"
        case visuals = "chantAnimation", visualRounds = "animatedRepetitions"
        case afterChant = "showsPostChantTimer"
        case roundChoices, minuteChoices, chosenCounts
        case legacySettles = "settles"                  // the former moon setting: settle into stillness, or not
    }

    private let defaults: UserDefaults

    /// The chant the start screen shows, kept only while the app runs: every launch opens on Aum Namah Shivaya, as
    /// Android's, whose splash glides onto its rim.
    var chant = Chant.aumNamahShivaya
    /// The measure last picked on the start screen, rounds or minutes, which it opens in.
    var pickedMeasure: SessionPlan.Measure {
        didSet { defaults.set(pickedMeasure.rawValue, forKey: Key.pickedMeasure.rawValue) }
    }
    var lengthOptions: LengthOptions {
        didSet { defaults.set(lengthOptions.rawValue, forKey: Key.lengthOptions.rawValue) }
    }
    var visuals: Visuals {
        didSet { save(visuals) }
    }
    var afterChant: AfterChant {
        didSet { defaults.set(afterChant == .meditationTimer, forKey: Key.afterChant.rawValue) }
    }
    /// The counts offered for each measure, in order. Each list is saved under its own key once it is changed.
    var choices: [SessionPlan.Measure: [Int]] {
        didSet {
            for (measure, counts) in choices where oldValue[measure] != counts {
                defaults.set(counts, forKey: Self.key(for: measure).rawValue)
            }
        }
    }
    /// The count chosen for each chant in each measure ("aumNamahShivaya.rounds": 108), 0 for the loop, as Android
    /// keeps them.
    var chosenCounts: [String: Int] {
        didSet { defaults.set(chosenCounts, forKey: Key.chosenCounts.rawValue) }
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        pickedMeasure = defaults.string(forKey: Key.pickedMeasure.rawValue).flatMap(SessionPlan.Measure.init(rawValue:))
            ?? .rounds
        lengthOptions = defaults.string(forKey: Key.lengthOptions.rawValue).flatMap(LengthOptions.init(rawValue:))
            ?? .roundsOrMinutes
        visuals = Self.visuals(in: defaults)
        afterChant = defaults.bool(forKey: Key.afterChant.rawValue) ? .meditationTimer : .shanti
        var choices = Self.defaultChoices
        for measure in choices.keys {
            if let saved = Self.counts(in: defaults, key: Self.key(for: measure)) { choices[measure] = saved }
        }
        self.choices = choices
        chosenCounts = defaults.dictionary(forKey: Key.chosenCounts.rawValue) as? [String: Int] ?? [:]
    }

    private static func key(for measure: SessionPlan.Measure) -> Key {
        switch measure {
        case .rounds: .roundChoices
        case .minutes: .minuteChoices
        }
    }

    /// A saved list of counts, in order and each once; nil if none was saved (or none is left).
    private static func counts(in defaults: UserDefaults, key: Key) -> [Int]? {
        guard let saved = defaults.array(forKey: key.rawValue) as? [Int] else { return nil }
        let counts = Array(Set(saved.filter { $0 > 0 })).sorted()
        return counts.isEmpty ? nil : counts
    }

    /// Stored as the mode's name and, for the first few rounds, how many.
    private static func visuals(in defaults: UserDefaults) -> Visuals {
        // integer(forKey:) also reads a launch argument's text
        let key = Key.visualRounds.rawValue
        let stored = defaults.object(forKey: key) == nil ? 3 : defaults.integer(forKey: key)
        let rounds = min(max(stored, visualRounds.lowerBound), visualRounds.upperBound)
        switch defaults.string(forKey: Key.visuals.rawValue) {
        case "throughout": return .throughout
        case "firstFew": return .first(rounds: rounds)
        case "off": return .off
        default:
            let settles = defaults.object(forKey: Key.legacySettles.rawValue) as? Bool ?? true
            return settles ? .first(rounds: rounds) : .throughout
        }
    }

    private func save(_ visuals: Visuals) {
        let name: String
        switch visuals {
        case .throughout: name = "throughout"
        case .first(let rounds):
            name = "firstFew"
            defaults.set(rounds, forKey: Key.visualRounds.rawValue)
        case .off: name = "off"
        }
        defaults.set(name, forKey: Key.visuals.rawValue)
    }
}
