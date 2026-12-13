import Foundation

/// The measured rhythm of a recording: one recitation after another. "Aum Namah Shivaya"'s (tools/analyze.py) are
/// each a breath of "Aum · Namah · Shivaaaya" followed by a long silent exhale; "Shiva Shiva"'s (tools/rounds.py) are
/// rounds of its melody, one straight after another.
struct ChantTimeline {
    /// One recitation of "Aum Namah Shivaya": when each word begins and when the voice ends, in seconds into the
    /// recording.
    struct Cycle { let aum, namah, shivaya, voiceEnd: Double }

    /// "Aum Namah Shivaya"'s recitations, word by word. Shiva Shiva's words are stored separately from its rounds.
    private let cycles: [Cycle]
    let duration: Double
    private let starts: [Double]        // when each recitation begins
    private let ends: [Double]          // when each ends: the voice falls silent, or the next round begins
    private let shivaWordStarts: [Double]
    private let shivaWordEnds: [Double]
    private let shivaPhraseStarts: [Double]
    let shivaVoiceCues: [(start: Double, end: Double)]
    let cueSampleRate: Double

    var hasShivaPhrases: Bool { !shivaPhraseStarts.isEmpty }

    static func load(_ name: String) -> ChantTimeline {
        guard let url = Bundle.main.url(forResource: name, withExtension: "json"),
              let data = try? Data(contentsOf: url), let timeline = ChantTimeline(json: data) else {
            fatalError("\(name).json missing from the bundle, or malformed")
        }
        return timeline
    }

    /// The recording loops, so a session can run any number of recitations: every file says `"repeats": true`, as
    /// Android's loader requires too.
    /// chant-loop.json: `{"duration": s, "cycles": [[aum, namah, shivaya, voiceEnd, ya], …]}`. (The fifth value, the
    /// onset of "ya" in the held vowel that tools/syllables.py adds, isn't used.)
    /// shiva-loop.json: `{"duration": s, "rounds": [[start, end], …], "chant": [[start, end], …],
    /// "shivas": [[start, end], …], "swell": {"rate": n, "values": […]}}`. `chant` marks the sung phrase in each
    /// round and `shivas` marks each word. The cue sample rate comes from the recording's swell data.
    init?(json data: Data) {
        struct Swell: Decodable { let rate: Double }
        struct File: Decodable {
            let duration: Double
            let repeats: Bool?
            let cycles: [[Double]]?
            let rounds: [[Double]]?
            let chant: [[Double]]?
            let shivas: [[Double]]?
            let swell: Swell?
        }
        guard let f = try? JSONDecoder().decode(File.self, from: data), f.duration > 0, f.repeats == true else {
            return nil
        }
        if let c = f.cycles {
            guard !c.isEmpty, c.allSatisfy({ $0.count >= 4 }) else { return nil }
            cycles = c.map { Cycle(aum: $0[0], namah: $0[1], shivaya: $0[2], voiceEnd: $0[3]) }
            starts = cycles.map(\.aum)
            ends = cycles.map(\.voiceEnd)
        } else if let r = f.rounds {
            guard !r.isEmpty, r.allSatisfy({ $0.count >= 2 }) else { return nil }
            cycles = []
            starts = r.map { $0[0] }
            ends = r.map { $0[1] }
        } else { return nil }
        duration = f.duration
        // as Android's ChantTimeline checks: each recitation ends after it begins, all in order within the recording
        guard Self.ascending(starts, within: duration), Self.ascending(ends, within: duration),
              zip(starts, ends).allSatisfy({ $0 < $1 }) else { return nil }
        cueSampleRate = f.swell?.rate ?? 1
        guard cueSampleRate > 0 else { return nil }
        let words = Self.orderedSpans(f.shivas ?? [])
        shivaWordStarts = words.map { $0.0 }
        shivaWordEnds = words.map { $0.1 }
        let phrases = Self.orderedSpans(f.chant ?? [])
        shivaPhraseStarts = phrases.map(\.start)
        shivaVoiceCues = f.shivas == nil ? phrases : words
    }

    /// Cues in order within the recording: the binary searches rely on it.
    private static func ascending(_ cues: [Double], within duration: Double) -> Bool {
        zip(cues, cues.dropFirst()).allSatisfy { $0 <= $1 } && cues.allSatisfy { (0...duration).contains($0) }
    }

    private static func orderedSpans(_ rows: [[Double]]) -> [(start: Double, end: Double)] {
        rows.filter { $0.count >= 2 }.map { ($0[0], $0[1]) }.sorted { $0.0 < $1.0 }
    }

    /// The latest word during its measured span or the requested release after it.
    func shivaWord(at t: Double, release: Double = 0) -> Range<Double>? {
        guard !shivaWordStarts.isEmpty else { return nil }
        let (pass, local) = position(at: t)
        let (i, offset) = cueIndex(upperBound(shivaWordStarts, local) - 1 + pass * shivaWordStarts.count,
                                   count: shivaWordStarts.count)
        guard shivaWordStarts.indices.contains(i), t < shivaWordEnds[i] + offset + release else { return nil }
        return (shivaWordStarts[i] + offset)..<(shivaWordEnds[i] + offset)
    }

    /// The current Shiva phrase, with its cues shifted to the pass in which it plays.
    func shivaPhrase(at t: Double) -> (index: Int, start: Double, nextStart: Double)? {
        guard !shivaPhraseStarts.isEmpty else { return nil }
        let (pass, local) = position(at: t)
        let index = upperBound(shivaPhraseStarts, local) - 1 + pass * shivaPhraseStarts.count
        guard index >= 0 else { return nil }
        return (index, cueTime(shivaPhraseStarts, index), cueTime(shivaPhraseStarts, index + 1))
    }

    /// The recitation sounding or last sounded at `t`; nil before the first "Aum".
    func cycle(at t: Double) -> Cycle? {
        cycle(at: started(at: t) - 1)
    }

    /// A recitation in the session, with its cues shifted to the pass where it plays.
    func cycle(at index: Int) -> Cycle? {
        guard index >= 0, !cycles.isEmpty else { return nil }
        let (i, offset) = cueIndex(index, count: cycles.count)
        guard cycles.indices.contains(i) else { return nil }
        let c = cycles[i]
        return Cycle(aum: c.aum + offset, namah: c.namah + offset, shivaya: c.shivaya + offset,
                     voiceEnd: c.voiceEnd + offset)
    }

    /// When recitation `i` (0-based) ends.
    func end(of i: Int) -> Double { cueTime(ends, i) }

    // MARK: Session length <-> count

    /// Recitation `n` (1-based) is done; the fade into silence begins.
    func fadeStart(count n: Int) -> Double { end(of: clamp(n) - 1) }

    /// Session length for `n` recitations: ends on the last one, resting a few seconds beyond it.
    func duration(count n: Int) -> Double { fadeStart(count: n) + 5 }

    /// How many complete recitations fit into `seconds` (at least one).
    func count(forSeconds seconds: Double) -> Int {
        var lo = 1, hi = max(1, started(at: seconds))
        while lo < hi {
            let mid = (lo + hi + 1) / 2
            if duration(count: mid) <= seconds { lo = mid } else { hi = mid - 1 }
        }
        return lo
    }

    func clamp(_ n: Int) -> Int { max(n, 1) }

    // MARK: Position in the recording

    /// How many recitations have begun by `t`.
    func started(at t: Double) -> Int {
        let (pass, local) = position(at: t)
        return pass * starts.count + upperBound(starts, local)
    }
    /// How many recitations have ended by `t`.
    func completed(at t: Double) -> Int {
        let (pass, local) = position(at: t)
        return pass * ends.count + upperBound(ends, local)
    }

    private func position(at t: Double) -> (pass: Int, local: Double) {
        guard t >= 0 else { return (0, t) }
        let pass = Int(t / duration)
        return (pass, t - Double(pass) * duration)
    }

    private func cueIndex(_ index: Int, count: Int) -> (index: Int, offset: Double) {
        guard index >= 0 else { return (index, 0) }
        return (index % count, Double(index / count) * duration)
    }

    private func cueTime(_ cues: [Double], _ index: Int) -> Double {
        let (i, offset) = cueIndex(index, count: cues.count)
        return cues[i] + offset
    }

    private func upperBound(_ a: [Double], _ x: Double) -> Int {
        var lo = 0, hi = a.count
        while lo < hi { let m = (lo + hi) / 2; if a[m] <= x { lo = m + 1 } else { hi = m } }
        return lo
    }
}
