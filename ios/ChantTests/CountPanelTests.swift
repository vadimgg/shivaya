import Foundation
import Testing
@testable import Chant

@Suite struct CountDraftTests {
    @Test func dialsForACount() {
        let draft = CountDraft(from: 108, places: 4, for: .adding)
        #expect(draft.digits == [0, 1, 0, 8])
        #expect(draft.lead == 1)
        #expect(draft.value == 108)
        #expect(draft.firstSignificant == 1)
        #expect(draft.purpose == .adding)
    }

    @Test func allZeros() {
        let draft = CountDraft(from: 0, places: 3, for: .changing(21))
        #expect(draft.digits == [0, 0, 0])
        #expect(draft.firstSignificant == 2, "the last dial, when all are zeros")
        #expect(draft.purpose == .changing(21))
    }

    @Test func moreDigitsThanPlaces() {
        let draft = CountDraft(from: 12345, places: 4, for: .adding)
        #expect(draft.lead == 0)
        #expect(draft.value == 12345)
    }

    @Test func setWrapsDigits() {
        var draft = CountDraft(from: 108, places: 4, for: .adding)
        draft.set(0, to: 12)
        #expect(draft.digits[0] == 2)
        draft.set(3, to: -1)
        #expect(draft.digits[3] == 9)
        #expect(draft.value == 2109)
        #expect(draft.firstSignificant == 0)
    }
}

@Suite struct ReelTests {
    /// The count panel's reel, as the user is judging it.
    let reel = CountPanelView.reel

    @Test func places() {
        #expect(reel.position(0) == 0)
        #expect(reel.position(1) == 78)
        #expect(reel.position(-1) == -78)
        #expect(reel.position(2) == 126)
        #expect(reel.position(0.5) == 39)
        for offset in [-3.5, -1, -0.25, 0, 0.6, 1, 2.75] {
            #expect(abs(reel.places(reel.position(offset)) - offset) < 1e-9, "places undoes position")
        }
    }

    @Test func sizeAndFade() {
        #expect(reel.scale(0) == 1)
        #expect(abs(reel.scale(1) - 0.45) < 1e-9)
        #expect(abs(reel.scale(2) - 0.42) < 1e-9)
        #expect(abs(reel.scale(20) - 0.36) < 1e-9, "no smaller than 0.8 of the next")
        #expect(reel.opacity(0) == 1)
        #expect(abs(reel.opacity(1) - 0.55) < 1e-9)
        #expect(abs(reel.opacity(2) - 0.42) < 1e-9)
        #expect(abs(reel.opacity(-2) - 0.42) < 1e-9)
        #expect(abs(reel.opacity(10) - 0.1) < 1e-9, "the least it keeps")
    }

    /// The start screen's wheel on its reel, as it was drawn before it had one: 104 pt a place, its size and fade
    /// easing to the next place and held beyond it.
    @Test func wheelAsBefore() {
        let wheel = Reel(Tokens.Layout.Setup.wheelReel)
        for offset in stride(from: -1.69, through: 1.69, by: 0.01) {
            let d = min(abs(offset), 1)
            #expect(abs(wheel.position(offset) - 104 * offset) < 1e-9)
            #expect(abs(wheel.scale(offset) - (1 - 0.62 * d)) < 1e-9)
            #expect(abs(wheel.opacity(offset) - (1 - 0.8 * d)) < 1e-9)
            #expect(abs(wheel.places(104 * offset) - offset) < 1e-9)
        }
    }
}
