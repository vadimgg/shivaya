import Foundation
import Testing
@testable import Chant

/// The preferences are read from the keys earlier versions wrote, so a listener's settings survive updates.
@MainActor
@Suite struct ChantPreferencesTests {
    /// A fresh, empty store for each test.
    let defaults: UserDefaults

    init() {
        let name = "ChantPreferencesTests.\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: name)!
        defaults.removePersistentDomain(forName: name)
    }

    func read(_ values: [String: Any] = [:]) -> ChantPreferences {
        for (key, value) in values { defaults.set(value, forKey: key) }
        return ChantPreferences(defaults: defaults)
    }

    @Test func freshInstall() {
        let p = read()
        #expect(p.chant == .aumNamahShivaya)
        #expect(p.pickedMeasure == .rounds)
        #expect(p.lengthOptions == .roundsOrMinutes)
        #expect(p.visuals == .first(rounds: 3))
        #expect(p.afterChant == .shanti)
        #expect(p.choices[.rounds] == [11, 21, 27, 54, 108, 216, 1008])
        #expect(p.choices[.minutes] == [5, 10, 15, 20, 30, 45, 60, 90, 120])
        #expect(p.chosenCounts.isEmpty)
    }

    @Test func oldVisualsKeys() {
        #expect(read(["chantAnimation": "throughout"]).visuals == .throughout)
        #expect(read(["chantAnimation": "off"]).visuals == .off)
        #expect(read(["chantAnimation": "firstFew", "animatedRepetitions": 9]).visuals == .first(rounds: 9))
    }

    @Test func visualRoundsAreClamped() {
        #expect(read(["chantAnimation": "firstFew", "animatedRepetitions": 5000]).visuals == .first(rounds: 999))
        #expect(read(["chantAnimation": "firstFew", "animatedRepetitions": 0]).visuals == .first(rounds: 1))
    }

    @Test func launchArgumentText() {
        // a launch argument arrives as text: `-animatedRepetitions 27`
        #expect(read(["chantAnimation": "firstFew", "animatedRepetitions": "27"]).visuals == .first(rounds: 27))
    }

    @Test func formerMoonSetting() {
        #expect(read(["settles": false]).visuals == .throughout)
        #expect(read(["settles": true, "animatedRepetitions": 9]).visuals == .first(rounds: 9))
    }

    @Test func otherOldKeys() {
        #expect(read(["durationOptions": "count"]).lengthOptions == .rounds)
        #expect(read(["durationOptions": "minutes"]).lengthOptions == .minutes)
        #expect(read(["durationOptions": "nonsense"]).lengthOptions == .roundsOrMinutes)
        #expect(read(["showsPostChantTimer": true]).afterChant == .meditationTimer)
    }

    @Test func savedCountLists() {
        #expect(read(["roundChoices": [108, 0, 11, 108, -3]]).choices[.rounds] == [11, 108], "in order, each once, > 0")
        #expect(read(["minuteChoices": [0]]).choices[.minutes] == ChantPreferences.defaultChoices[.minutes], "none left")
        #expect(read(["chosenCounts": ["aumNamahShivaya.rounds": 54]]).chosenCounts == ["aumNamahShivaya.rounds": 54])
    }

    @Test func savedMeasure() {
        let p = read(["chant": "shivaShiva", "mode": "minutes"])
        #expect(p.chant == .aumNamahShivaya, "every launch opens on Aum: an earlier version's saved chant is ignored")
        #expect(p.pickedMeasure == .minutes)
        #expect(read(["mode": "nonsense"]).pickedMeasure == .rounds)
    }

    @Test func roundTrip() {
        let p = read()
        p.chant = .shivaShiva
        p.pickedMeasure = .minutes
        p.lengthOptions = .minutes
        p.visuals = .first(rounds: 27)
        p.afterChant = .meditationTimer
        p.choices[.rounds] = [11, 108]
        p.chosenCounts = ["shivaShiva.minutes": 20]
        let q = read()
        #expect(q.chant == .aumNamahShivaya, "every launch opens on Aum")
        #expect(q.pickedMeasure == .minutes)
        #expect(defaults.string(forKey: "chant") == nil && defaults.string(forKey: "mode") == "minutes")
        #expect(q.lengthOptions == .minutes)
        #expect(q.visuals == .first(rounds: 27))
        #expect(q.afterChant == .meditationTimer)
        #expect(q.choices[.rounds] == [11, 108])
        #expect(defaults.object(forKey: "minuteChoices") == nil, "an unchanged list isn't saved")
        #expect(q.chosenCounts == ["shivaShiva.minutes": 20])
        p.visuals = .off
        #expect(read().visuals == .off)
        #expect(defaults.string(forKey: "chantAnimation") == "off", "saved under the old key")
    }
}
