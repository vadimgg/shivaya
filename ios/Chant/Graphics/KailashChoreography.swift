import Foundation

struct ShivaStorm: Equatable {
    let time, atlasTime: Double
    let phraseIndex: Int
    let amount: Double
}

struct KailashLight {
    var aware = 1.0
    var shiva = 1.0
    var storm: ShivaStorm?
    /// On the start screen: seconds since its latest gust rose (ShivaGusts), or −1.
    var gust = -1.0

    static let startScreen = KailashLight(shiva: 0)
}

/// Shiva Shiva's start screen, now and then, as Aum's has its drops: the wind gusts at Kailash's summit and the snow
/// streaming off it swells brighter; then a wave of moonlight leaves the summit, runs down over the snow and the ridges
/// (Kailash.metal), and on down the screen through the number, its words and Begin (SetupView), lighting them as Aum's
/// landing light does. Unevenly, and a little further apart than Aum's drops: the mountain's slower time.
enum ShivaGusts {
    /// Kailash's summit (kailash.json's, as the shader's SUMMIT) as a fraction of the screen's height, which the
    /// picture fills.
    static let summitY = KailashTuning.current.summit[1] / KailashTuning.current.canvas[1]
    /// The wave leaves the summit `lead` s after its gust rises, and travels `speed` screen heights a second.
    static let lead = 0.6, speed = 0.2
    /// From a gust rising until the last of its light has settled on Begin.
    static let span = 6.5
    private static let first = 4.0
    private static let gaps = [12.6, 15.8, 11.4, 17.2, 13.7, 16.3, 11.9, 14.8]

    /// The latest gust to rise by `since` (seconds into the screen), if any, and the next.
    static func around(_ since: Double) -> (last: Double?, next: Double) {
        var at = first, k = 0
        var last: Double?
        while at <= since { last = at; at += gaps[k % gaps.count]; k += 1 }
        return (last, at)
    }

    /// Seconds since the latest gust rose, while its light lasts; otherwise −1.
    static func age(_ since: Double) -> Double {
        guard let last = around(since).last, since - last < span else { return -1 }
        return since - last
    }

    /// How far the wave has gone from the summit `age` s after its gust rose (screen heights; negative before it leaves).
    static func reach(age: Double) -> Double { (age - lead) * speed }

    /// When the wave reaches something at `y` (a fraction of the screen's height): seconds after its gust rose.
    static func arrival(atY y: Double) -> Double { lead + abs(y - summitY) / speed }
}

/// Prepared once for the recording and shared by the live scene and offline preview, to the numbers in kailash.json
/// (KailashTuning), which Android's KailashChoreography follows too.
struct KailashChoreography {
    private let timeline: ChantTimeline
    private let storm: KailashTuning.Storm
    private let awareness: [Float]

    init(timeline: ChantTimeline, tuning: KailashTuning) {
        self.timeline = timeline
        storm = tuning.storm
        awareness = Self.sampleAwareness(timeline, tuning.awareness)
    }

    func light(at elapsed: Double, stormAmount: Double = 0) -> KailashLight {
        KailashLight(aware: awareness(at: elapsed), storm: storm(at: elapsed, amount: stormAmount))
    }

    private func awareness(at elapsed: Double) -> Double {
        guard !awareness.isEmpty else { return 1 }
        // Awareness stays where it reached when the recording loops.
        let x = min(max(elapsed * timeline.cueSampleRate, 0), Double(awareness.count - 1))
        let i = Int(x), j = min(i + 1, awareness.count - 1), u = x - Double(i)
        let a = Double(awareness[i]), b = Double(awareness[j])
        return a + (b - a) * smoothstep(0, 1, u)
    }

    /// Reveal a little more a moment after each word, reaching full awareness by the last step.
    private static func sampleAwareness(_ timeline: ChantTimeline, _ steps: KailashTuning.Awareness) -> [Float] {
        let words = timeline.shivaVoiceCues
        guard !words.isEmpty else { return [] }
        let reach = steps.reach
        let rate = timeline.cueSampleRate
        var from = 0.0, target = 0.0, start = -1e9
        var word = 0

        func level(at time: Double) -> Double { from + (target - from) * smoothstep(start, start + steps.ease, time) }

        return (0...Int(timeline.duration * rate)).map { sample in
            let time = Double(sample) / rate
            while word < words.count {
                let cue = words[word].start + steps.delay
                guard cue <= time else { break }
                let opensPhrase = word == 0 || words[word].start - words[word - 1].end > steps.phraseGap
                let breath = steps.breath * (opensPhrase ? steps.phraseBreath : 1)
                let kept = word == reach.count - 1 ? 1 : reach[min(word, reach.count - 1)] - breath
                from = level(at: cue)
                target = max(kept, target)
                start = cue
                word += 1
            }
            return Float(level(at: time))
        }
    }

    /// The baked storm's place for the phrase coming: it plays through the clip so that its sung phrase begins as the
    /// recording's does, stretched to the time until the next phrase.
    private func storm(at elapsed: Double, amount: Double) -> ShivaStorm? {
        guard amount > 0, timeline.hasShivaPhrases else { return nil }
        let lead = storm.leadIn, clipLength = storm.length
        guard let phrase = timeline.shivaPhrase(at: elapsed + lead) else {
            return ShivaStorm(time: elapsed, atlasTime: 0, phraseIndex: 0, amount: amount)
        }
        let period = phrase.nextStart - phrase.start
        let atlasTime = clipLength * min((elapsed + lead - phrase.start) / period, 1)
        return ShivaStorm(time: elapsed, atlasTime: atlasTime, phraseIndex: phrase.index, amount: amount)
    }
}
