import Foundation
import Testing
@testable import Chant

@Suite struct SessionPlanTests {
    let aum = ChantTimeline.load("chant-loop")

    func plan(_ lengthOptions: ChantPreferences.LengthOptions = .roundsOrMinutes,
              measure: SessionPlan.Measure = .rounds, chosen: [String: Int] = [:], rounds: [Int] = [11, 54, 108, 216],
              minutes: [Int] = [5, 15, 30]) -> SessionPlan {
        SessionPlan(chant: .aumNamahShivaya, pickedMeasure: measure, lengthOptions: lengthOptions,
                    chosenCounts: chosen, lists: [.rounds: rounds, .minutes: minutes])
    }

    @Test func measureFollowsSettings() {
        #expect(plan(measure: .minutes).measure == .minutes)
        #expect(plan(.rounds, measure: .minutes).measure == .rounds, "Settings offers rounds only")
        #expect(plan(.minutes, measure: .rounds).measure == .minutes, "Settings offers minutes only")
        var p = plan(.rounds)
        p.measure = .minutes
        #expect(p.pickedMeasure == .minutes, "the pick is kept for when both are offered again")
        #expect(p.measure == .rounds)
    }

    @Test func targetPerChantAndMeasure() {
        #expect(plan().target == .finite(108), "the default rounds")
        #expect(plan(measure: .minutes).target == .finite(15), "the default minutes")
        #expect(plan(chosen: ["aumNamahShivaya.rounds": 54]).target == .finite(54))
        #expect(plan(chosen: ["aumNamahShivaya.rounds": 0]).target == .loop)
        #expect(plan(chosen: ["aumNamahShivaya.rounds": 20000]).target == .finite(108), "out of range")
        #expect(plan(chosen: ["shivaShiva.rounds": 54]).target == .finite(108), "the other chant's")
        var p = plan()
        p.target = .loop
        #expect(p.chosenCounts == ["aumNamahShivaya.rounds": 0])
        p.measure = .minutes
        p.target = .finite(30)
        #expect(p.chosenCounts == ["aumNamahShivaya.rounds": 0, "aumNamahShivaya.minutes": 30])
    }

    @Test func choicesIncludeTheTargetAndTheLoop() {
        #expect(plan().choices == [.finite(11), .finite(54), .finite(108), .finite(216), .loop])
        let p = plan(chosen: ["aumNamahShivaya.rounds": 21])
        #expect(p.choices == [.finite(11), .finite(21), .finite(54), .finite(108), .finite(216), .loop],
                "a target taken off the list stays offered")
        #expect(p.lists[.rounds] == [11, 54, 108, 216], "without being saved back")
    }

    @Test func addChoice() {
        var p = plan()
        p.addChoice(27)
        #expect(p.lists[.rounds] == [11, 27, 54, 108, 216])
        #expect(p.target == .finite(27))
        p.addChoice(108)
        #expect(p.lists[.rounds] == [11, 27, 54, 108, 216], "once")
        p.addChoice(10000)
        #expect(p.target == .finite(108), "out of range: nothing")
        #expect(p.lists[.minutes] == [5, 15, 30], "the other measure's list is untouched")
    }

    @Test func changeChoice() {
        var p = plan()
        p.changeChoice(54, to: 1008)
        #expect(p.lists[.rounds] == [11, 108, 216, 1008])
        #expect(p.target == .finite(1008))
        p.changeChoice(1008, to: 11)
        #expect(p.lists[.rounds] == [11, 108, 216], "into one already offered")
        p.changeChoice(11, to: 0)
        #expect(p.lists[.rounds] == [11, 108, 216], "out of range: nothing")
    }

    @Test func removeChoice() {
        var p = plan(chosen: ["aumNamahShivaya.rounds": 108])
        #expect(p.canRemoveChoice)
        p.removeChoice()
        #expect(p.lists[.rounds] == [11, 54, 216])
        #expect(p.target == .finite(216), "the next larger")
        p.removeChoice()
        #expect(p.target == .finite(54), "else the next smaller")
        p.target = .loop
        #expect(!p.canRemoveChoice, "the loop stays")
        var last = plan(rounds: [108])
        #expect(!last.canRemoveChoice, "the last count stays")
        last.removeChoice()
        #expect(last.lists[.rounds] == [108])
    }

    @Test func limit() throws {
        let rounds = try #require(plan().limit(for: .finite(9), in: aum))
        #expect(rounds.count == 9)
        #expect(rounds.endTime == aum.duration(count: 9) && rounds.fadeAt == aum.fadeStart(count: 9))
        let minutes = try #require(plan(measure: .minutes).limit(for: .finite(15), in: aum))
        #expect(minutes.count == aum.count(forSeconds: 900))
        #expect(minutes.endTime <= 900)
        #expect(plan().limit(for: .loop, in: aum) == nil)
        #expect(plan().limit(for: .finite(0), in: aum) == nil)
        #expect(plan(measure: .minutes).limit(for: .finite(1000), in: aum) == nil)
    }
}
