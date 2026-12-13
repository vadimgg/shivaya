import Foundation
import Testing
@testable import Chant

@MainActor
@Suite struct SessionDisplayTests {
    let aum = ChantTimeline.load("chant-loop")
    let shiva = ChantTimeline.load("shiva-loop")

    func display(_ visuals: ChantPreferences.Visuals, chant: Chant = .aumNamahShivaya,
                 count: Int? = nil) -> SessionDisplay {
        let timeline = chant == .aumNamahShivaya ? aum : shiva
        let limit = count.map {
            SessionPlan.Limit(count: $0, endTime: timeline.duration(count: $0), fadeAt: timeline.fadeStart(count: $0))
        }
        return SessionDisplay(ChantSession.Run(chant: chant, timeline: timeline, limit: limit, visuals: visuals))
    }

    @Test func visualsOff() {
        let d = display(.off)
        let s = d.sample(at: 30)
        #expect(s.mode == .stillness && s.stillness == 1 && s.dim == 0)
        #expect(s.picture == .opening)
        #expect(s.notice == nil)
    }

    @Test func askingForVisualsWhenOff() {
        let d = display(.off)
        d.choose(.visuals, at: 10)
        #expect(d.chosen == .visuals)
        #expect(d.sample(at: 10).stillness == 1)
        #expect(d.sample(at: 10 + SessionDisplay.stillnessFade).stillness == 0)
        #expect(d.sample(at: 11).picture == .chant)
        d.choose(.stillness, at: 20)
        #expect(d.sample(at: 30).picture == .chant, "the picture keeps following the chant")
    }

    @Test func throughout() {
        let s = display(.throughout).sample(at: 500)
        #expect(s.mode == .visuals && s.stillness == 0 && s.notice == nil && s.picture == .chant)
    }

    @Test func aumSettlesAfterItsRounds() {
        let d = display(.first(rounds: 3))
        let noticeAt = aum.end(of: 2)
        let settleAt = KindleLight.folded(aum, 2)
        #expect(d.sample(at: noticeAt - 0.01).notice == nil)
        #expect(d.sample(at: noticeAt).notice == .settling)
        #expect(d.sample(at: settleAt - 1.01).mode == .visuals)
        #expect(d.sample(at: settleAt - 1).mode == .stillness)
        #expect(d.sample(at: settleAt + 1.5).stillness == 1)
        #expect(d.sample(at: settleAt + 1.5).notice == nil)
    }

    @Test func shivaSettlesAfterItsRounds() {
        let d = display(.first(rounds: 1), chant: .shivaShiva)
        let end = shiva.end(of: 0)
        #expect(d.sample(at: end - 4.01).notice == nil)
        #expect(d.sample(at: end - 4).notice == .settling)
        #expect(d.sample(at: end + 2.5).stillness == 1)
    }

    @Test func noSettlingWhenTheSessionEndsFirst() {
        let d = display(.first(rounds: 9), count: 9)
        #expect(d.sample(at: aum.duration(count: 9)).stillness == 0)
        #expect(d.sample(at: aum.duration(count: 9)).notice == nil)
    }

    @Test func dimmingEasesFromWhereItStood() {
        let d = display(.throughout)
        d.choose(.dimmed, at: 40)
        #expect(d.sample(at: 40).dim == 0)
        let halfway = d.sample(at: 40 + SessionDisplay.dimFade / 2).dim
        #expect(halfway > 0.4 && halfway < 0.6)
        #expect(d.sample(at: 40 + SessionDisplay.dimFade).dim == 1)
        #expect(d.sample(at: 40 + SessionDisplay.stillnessFade).stillness == 1)
        d.choose(.visuals, at: 50)
        #expect(d.sample(at: 50).dim == 1)
        #expect(d.sample(at: 50 + SessionDisplay.stillnessFade).stillness == 0)
        #expect(d.sample(at: 50 + SessionDisplay.dimFade).dim == 0)
    }
}
