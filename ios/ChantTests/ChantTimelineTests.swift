import Foundation
import Testing
@testable import Chant

@Suite struct ChantTimelineTests {
    let aum = ChantTimeline.load("chant-loop")
    let shiva = ChantTimeline.load("shiva-loop")

    @Test func aumCycles() throws {
        let first = try #require(aum.cycle(at: 0))
        #expect(first.aum == 2.841021)
        #expect(first.voiceEnd == 12.401021)
        #expect(aum.cycle(at: -1) == nil)
        #expect(aum.cycle(at: 1.0) == nil, "nothing before the first Aum")
        #expect(aum.cycle(at: first.aum)?.aum == first.aum)
    }

    @Test func loopRepeatsShiftCues() throws {
        let n = aum.started(at: aum.duration - 1e-6)
        #expect(n == 8, "recitations in one pass")
        let first = try #require(aum.cycle(at: 0))
        let again = try #require(aum.cycle(at: n))
        #expect(abs(again.aum - (first.aum + aum.duration)) < 1e-9)
        #expect(abs(again.shivaya - (first.shivaya + aum.duration)) < 1e-9)
        #expect(abs(aum.end(of: n + 2) - (aum.end(of: 2) + aum.duration)) < 1e-9)
        for t in stride(from: 0.0, to: aum.duration, by: 1.7) {
            #expect(aum.started(at: t + aum.duration) == aum.started(at: t) + n)
            #expect(aum.completed(at: t + 2 * aum.duration) == aum.completed(at: t) + 2 * n)
        }
    }

    @Test func position() {
        #expect(aum.started(at: 0) == 0)
        #expect(aum.started(at: 2.841021) == 1)
        #expect(aum.completed(at: 12.40102) == 0)
        #expect(aum.completed(at: 12.401021) == 1)
        #expect(aum.started(at: -5) == 0)
    }

    @Test func sessionLength() {
        #expect(aum.clamp(0) == 1)
        #expect(aum.clamp(5000) == 5000, "a looping recording has no upper limit")
        for n in [1, 3, 8, 9, 108] {
            #expect(abs(aum.duration(count: n) - (aum.end(of: n - 1) + 5)) < 1e-9)
            #expect(aum.count(forSeconds: aum.duration(count: n)) == n)
            #expect(aum.count(forSeconds: aum.duration(count: n) - 0.01) == max(n - 1, 1))
        }
        #expect(aum.count(forSeconds: 0) == 1, "at least one")
    }

    @Test func shivaRoundsAndWords() throws {
        #expect(shiva.started(at: shiva.duration - 1e-6) == 10, "rounds in one pass")
        #expect(shiva.hasShivaPhrases)
        #expect(shiva.cycle(at: 0) == nil, "Shiva Shiva has rounds, not Aum's cycles")
        #expect(shiva.shivaWord(at: 10) == 9.14..<11.74)
        #expect(shiva.shivaWord(at: 12.5) == nil, "between the words")
        #expect(shiva.shivaWord(at: 12.5, release: 1) == 9.14..<11.74)
        let later = try #require(shiva.shivaWord(at: 10 + shiva.duration))
        #expect(abs(later.lowerBound - (9.14 + shiva.duration)) < 1e-9)

        let phrase = try #require(shiva.shivaPhrase(at: 10))
        #expect(phrase.index == 0 && phrase.start == 9.14 && phrase.nextStart == 27.806)
        #expect(shiva.shivaPhrase(at: 5) == nil, "before the first phrase")
        let wrapped = try #require(shiva.shivaPhrase(at: shiva.duration + 10))
        #expect(wrapped.index == 10)
        #expect(abs(wrapped.start - (9.14 + shiva.duration)) < 1e-9)
    }

    @Test func rejectsMalformedFiles() {
        func parse(_ json: String) -> ChantTimeline? { ChantTimeline(json: Data(json.utf8)) }
        #expect(parse(#"{"duration": 10, "repeats": true, "cycles": [[1, 2, 3, 4]]}"#) != nil)
        #expect(parse(#"{"duration": 10, "cycles": [[1, 2, 3, 4]]}"#) == nil, "doesn't loop")
        #expect(parse(#"{"duration": 10, "repeats": false, "cycles": [[1, 2, 3, 4]]}"#) == nil, "doesn't loop")
        #expect(parse(#"{"duration": 0, "repeats": true, "cycles": [[1, 2, 3, 4]]}"#) == nil, "no length")
        #expect(parse(#"{"duration": 10, "repeats": true, "cycles": []}"#) == nil, "no recitations")
        #expect(parse(#"{"duration": 10, "repeats": true, "cycles": [[1, 2, 3]]}"#) == nil, "a short row")
        #expect(parse(#"{"duration": 10, "repeats": true, "cycles": [[5, 6, 7, 8], [1, 2, 3, 4]]}"#) == nil, "out of order")
        #expect(parse(#"{"duration": 10, "repeats": true, "cycles": [[5, 6, 7, 4]]}"#) == nil, "ends before it begins")
        #expect(parse(#"{"duration": 10, "repeats": true, "cycles": [[1, 2, 3, 11]]}"#) == nil, "beyond the recording")
        #expect(parse(#"{"duration": 10, "repeats": true, "rounds": [[0, 5], [5, 10]]}"#) != nil)
        #expect(parse(#"{"duration": 10, "repeats": true}"#) == nil, "neither cycles nor rounds")
        #expect(parse(#"{"duration": 10, "repeats": true, "rounds": [[0, 5]], "swell": {"rate": 0}}"#) == nil, "no cue rate")
    }
}
