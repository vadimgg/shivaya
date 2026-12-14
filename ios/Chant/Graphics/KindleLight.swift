import Foundation

/// The sky at one moment of the chant: a pure function of the chant clock and the voice level, which `KindleRenderer`
/// hands to Kindle.metal.
/// Each recitation begins in absolute darkness. A drop of light falls down the beam, leaving a trail that fades fast,
/// and strikes the linga exactly as "Aum" sounds; the linga glows into sight and its aura grows as it takes the light in.
/// The universe expands out of it, gathering pace through "Namah", its acceleration greatest as "Shivaya" sounds, and is
/// at its fullest as the voice ends; then it collapses, quickly at first, slowing down slowly into darkness again.
struct KindleLight {
    var progress = 0.0      // how far the overflow has spread: 0 … 1.2 (Kindle.metal's stages)
    var gain = 1.0          // dims a little as it folds
    var presence = 0.0      // the linga itself: dark until the drop of light strikes it, dark again once folded
    var fall = -1.0         // seconds since the drop of light set off down the beam (it strikes at dropTime); -1 none
    var charge = 0.0        // how charged the aura is
    var fed = 0.0           // how much of the drop's light the stone has taken in: 0 as it strikes … 1
    var glowing = 0.0       // frame 4's glow about the stone, spread out through "Namah": 0 … 1
    var cosmos = 0.0        // the universe to the fore while "Shivaya" is held: 0 … 1
    var seed = 0.0          // which recitation's drop it is: its splash scatters differently each time
    var resting = 0.0       // the quiet screens' golden rim in the darkness: 0 … 1
    var dropTop = KindleLight.sessionDropTop   // where the drop gathers and lets go (image y)
    var quiet = 0.0         // stillness: 0 the full painting … 1 only the golden rim (and the words), to spare power
    var quietRim = 0.0      // the rim's light in stillness, glowing softly on each "Aum"
    var dim = 0.0           // the listener's dimming in stillness: 0 … 1, nearly black
    var dropTime = KindleLight.fallTime   // how long this drop takes, from gathering to landing
    var hang = AumTuning.current.timings.hang   // how long it hangs as it gathers before it lets go (s)
    var pull = AumTuning.current.timings.pull   // how it gathers speed: its place down the beam ∝ time^pull
    var energy = 0.0        // the aura's own clock, running faster as "Namah" accelerates and "Shivaya" peaks
    var voice = 0.0
    var clock = 0.0
    var words = [SIMD4<Float>](repeating: .zero, count: 3)  // AUM, Namah, Shivaya: (formed, gone, Devanagari formed, 0)
    var entering = 0.0      // 1 from the drop's strike while it builds up, 0 as it folds

    // The timings come from shared/chant-assets/aum.json (AumTuning), which the Android port and the offline preview
    // read too. The curves' own coefficients stay in code: the choreography fixtures (shared/fixtures) keep the two
    // apps' curves equal.
    /// From the moment the drop of light gathers to its landing: it hangs a moment (`hang`, 0.22 s), lets go and falls
    /// ever faster, heavy, and strikes the stone exactly as "Aum" sounds.
    static let fallTime = AumTuning.current.timings.fallTime
    /// On the quiet screens the drop is drawn out of the letters and falls at once, quickly: no hanging, a weight's fall.
    static let restingDropTime = AumTuning.current.timings.restingDropTime
    /// The stone has folded back into darkness at least this long before the next "Aum".
    static let darkBefore = AumTuning.current.timings.darkBefore
    /// Where the session's drop gathers (image y): just below the Dynamic Island.
    static let sessionDropTop = AumTuning.current.timings.sessionDropTop

    init() {}

    // MARK: The session

    /// What the session's picture follows: the chant, or nothing yet (its opening image: the rim at rest and the
    /// words, while the visuals have been off from the start).
    enum Picture { case opening, chant }

    /// At `t` seconds into the recording, with the voice at `level` (0…1), `quiet` still (0 the full visuals) and
    /// `dim` dimmed.
    ///
    /// Each part follows its own recitation, looking ahead by its own lead: the words from 0.3 s before the next
    /// "Aum" (each gathers as it is sung), the drop from when it sets off (`fallTime` before), the picture's own
    /// clocks from a little before that (in the darkness), and its light from the recitation sounding now.
    init(_ timeline: ChantTimeline, t: Double, level: Double, quiet: Double = 0, dim: Double = 0,
         picture: Picture = .chant, showWords: Bool = true) {
        self.init()
        clock = t
        self.quiet = quiet
        self.dim = dim
        /// The recitation begun `lead` seconds from now (−1 before the first).
        func recitation(ahead lead: Double) -> Int { timeline.started(at: t + lead) - 1 }
        if showWords, let cue = timeline.cycle(at: recitation(ahead: 0.3)) { words = Self.words(cue, t: t) }
        guard picture == .chant else {
            quietRim = 0.8
            return
        }
        if quiet > 0, let c = timeline.cycle(at: t) {
            // in stillness the rim glows softly as each "Aum" sounds, and settles, done within 3 s (so the screen
            // can rest unchanged, undrawn, until the next)
            let glow = smoothstep(c.aum - 0.15, c.aum + 0.35, t) * (1 - smoothstep(c.aum + 0.35, c.aum + 3.0, t))
            quietRim = quiet * (0.8 + 0.7 * glow)
        } else {
            quietRim = 0.8 * quiet
        }
        voice = pow(min(max(level, 0), 1), 1.3)
        let soundingRecitation = recitation(ahead: 0)
        // the recitation whose own clocks run now: the next one takes over in the darkness just before its drop sets
        // off (not at its "Aum", where the drop strikes into a lit stone), so they never jump in sight
        let clockRecitation = recitation(ahead: Self.fallTime + 0.4)
        var folding = 0.0, shown = 0.0
        for i in [soundingRecitation, soundingRecitation + 1] {
            guard let c = timeline.cycle(at: i) else { continue }
            let folded = Self.folded(timeline, i)
            shown = max(shown, Self.seen(c, t: t, folded: folded))
            presence = max(presence, Self.lit(c, t: t) * Self.faded(t, folded: folded))
            entering = max(entering, Self.entered(c, t: t) * (1 - smoothstep(c.voiceEnd - 0.2, c.voiceEnd + 1.2, t)))
            charge = max(charge, Self.charge(c, t: t))
            fed = max(fed, Self.intake(c, t: t) * Self.faded(t, folded: folded))
            glowing = max(glowing, Self.glowing(c, t: t, folded: folded))
            cosmos = max(cosmos, Self.cosmos(c, t: t))
            if i == clockRecitation {
                folding = Self.fold(c, t: t, folded: folded)
                energy = Self.energy(c, t: t)
            }
        }
        // the drop of light on its way down, or its trail fading after the strike
        let dropRecitation = recitation(ahead: Self.fallTime)
        if let c = timeline.cycle(at: dropRecitation) {
            drop(setOff: c.aum - Self.fallTime, index: dropRecitation, t: t)
        }
        progress = Self.spread(seen: shown)
        gain = 1 - 0.25 * folding
    }

    /// The drop that set off at `setOff` (the `index`th): falling, then its trail and splash fading for a few seconds.
    private mutating func drop(setOff: Double, index: Int, t: Double) {
        let since = t - setOff
        if since < dropTime + 6 { fall = since; seed = Double(index % 251) }
    }

    // MARK: The quiet screens

    /// One of the quiet screens' drops: when it sets off (seconds into the screen), and which it is (its splash's seed).
    struct RestingDrop: Equatable {
        let setOff: Double
        let index: Int
    }

    /// On the quiet screens a drop gathers this long before it sets off: the title's glints run in to it.
    static let restingGather = AumTuning.current.timings.restingGather

    /// The quiet screens' drop on its way at `since`, if one is: gathering under the title, or falling until it lands.
    static func restingDropOnItsWay(since: Double) -> RestingDrop? {
        let drops = restingDrops(since: since)
        if let last = drops.last, since < last + restingDropTime {
            return RestingDrop(setOff: last, index: drops.index)
        }
        if let next = drops.next, since >= next - restingGather {
            return RestingDrop(setOff: next, index: drops.last == nil ? 0 : drops.index + 1)
        }
        return nil
    }

    /// How long after a quiet screen's drop lands the stone has folded back down to the rim alone (s).
    static let restingFolded = 4.6

    /// When the quiet screens' last drop will have played out, while it is playing out at `since`: landed, the light it
    /// brought still in the stone, not yet folded back down to the rim (`restingFolded` after it landed); nil otherwise.
    static func restingDropPlayingOut(since: Double) -> Double? {
        guard let last = restingDrops(since: since).last else { return nil }
        let landed = last + restingDropTime
        let done = landed + restingFolded
        return since >= landed && since < done ? done : nil
    }

    /// The quiet screens' drops, at uneven intervals (never a beat): when the latest set off (nil before the first)
    /// and which it was, and when the next will. With `only`, that drop alone (the one carrying a change of chant).
    static func restingDrops(since: Double, only drop: RestingDrop? = nil) -> (last: Double?, index: Int, next: Double?) {
        if let drop {
            return since < drop.setOff ? (nil, drop.index, drop.setOff) : (drop.setOff, drop.index, nil)
        }
        let gaps = [8.4, 10.8, 7.6, 12.2, 9.1, 11.4, 7.9, 10.1]
        var setOff = 3.5, k = 0, last: Double?, index = 0
        while setOff <= since { last = setOff; index = k; setOff += gaps[k % gaps.count]; k += 1 }
        return (last, index, setOff)
    }

    /// The quiet screens (the start and the end): in the darkness only the linga's golden rim (the user's "Golden Rim
    /// in Darkness", fitted onto the session's stone: tools/rest.py), coming out of darkness as the screen appears
    /// (`since`, seconds). With `drops`, now and then, unevenly, the session's own "Aum" plays, unchanged: its drop of
    /// light falls and lands, splatters, the stone wakes from where it entered and its aura takes the drop's light in;
    /// then, as at a recitation's end, it folds back down to the rim before the next drop. With `only`, that drop alone.
    static func resting(since: Double, drops: Bool = true, dropTop: Double = sessionDropTop,
                        only drop: RestingDrop? = nil) -> KindleLight {
        var l = KindleLight()
        l.dropTop = dropTop
        l.dropTime = restingDropTime
        l.hang = 0
        l.pull = AumTuning.current.timings.restingPull
        l.clock = since
        l.energy = since                        // one steady clock: the rim's light never jumps between drops
        let shown = smoothstep(0, 3.5, since)
        if drops, case let (setOff?, index, _) = restingDrops(since: since, only: drop) {
            let a = setOff + l.dropTime                                   // where it lands: its "Aum"
            let c = ChantTimeline.Cycle(aum: a, namah: a + 2.2, shivaya: a + 3.7, voiceEnd: a + 9.5)
            let fade = faded(since, folded: a + restingFolded)           // back down to the rim
            l.drop(setOff: setOff, index: index, t: since)
            l.presence = lit(c, t: since) * fade
            l.entering = entered(c, t: since) * fade
            l.fed = intake(c, t: since) * fade
            l.charge = 0.35 * intake(c, t: since) * fade                 // "Aum"'s own charge: the drop taken in
        }
        l.resting = shown * (1 - 0.8 * l.presence)                       // the woken stone's own rim takes over
        return l
    }

    // MARK: Drawing only what changes

    /// Full stillness: only the rim and the words are drawn, at most 30 times a second.
    var isStill: Bool { quiet >= 0.999 }

    /// The quiet screens between drops: the golden rim alone, streaming slowly (a cycle in 3.5 s, Kindle.metal), with
    /// no drop falling or splashing and the stone not woken.
    var isRimAlone: Bool {
        resting > 0 && quiet == 0 && fall < 0 && presence == 0 && entering == 0 && fed == 0 && charge == 0
    }

    /// How often its frame needs drawing: 30 times a second while it changes slowly (stillness, the rim alone), 60
    /// while a drop falls and the light moves.
    var framesPerSecond: Int { isStill || isRimAlone ? 30 : 60 }

    /// What a frame shows, while a few numbers can tell it: `KindleSky` draws a frame only when this differs from the
    /// last one drawn (that frame stays on screen meanwhile), and every frame while it is nil. In full stillness, the
    /// words' states, the rim's light and the dimming; in the darkness between recitations with no word showing,
    /// nothing at all.
    var frameKey: [Float]? {
        if isStill {
            let q: (Float) -> Float = { ($0 * 200).rounded() }
            return words.flatMap { [q($0.x), q($0.y), q($0.z)] } + [q(Float(quietRim)), q(Float(dim))]
        }
        return isDark ? [] : nil
    }

    /// Nothing lit, no drop and no word showing: Kindle.metal then draws only black, whatever the other values are.
    private var isDark: Bool {
        presence == 0 && resting == 0 && fall < 0 && quiet <= 0.001
            && words.allSatisfy { $0.x < 0.001 || $0.y > 0.999 }
    }

    // MARK: One recitation

    /// When recitation `i` has folded back into darkness: slowly through the exhale, leaving a moment of absolute
    /// darkness before the next drop of light sets off.
    static func folded(_ timeline: ChantTimeline, _ i: Int) -> Double {
        guard let c = timeline.cycle(at: i) else { return 0 }
        guard let next = timeline.cycle(at: i + 1) else { return c.voiceEnd + 5.8 }
        return min(c.voiceEnd + 5.8, next.aum - darkBefore)
    }

    /// The stone coming to light as the drop strikes it, the moment "Aum" sounds.
    static func lit(_ c: ChantTimeline.Cycle, t: Double) -> Double { smoothstep(c.aum - 0.25, c.aum + 0.6, t) }

    /// What is left of the stone's light as it folds back into darkness by `folded`: 1 … 0 over its last 1.8 s.
    static func faded(_ t: Double, folded: Double) -> Double { 1 - smoothstep(folded - 1.8, folded, t) }

    /// The drop's light entering the stone: 0 … 1 by its strike.
    static func entered(_ c: ChantTimeline.Cycle, t: Double) -> Double { smoothstep(c.aum - 0.3, c.aum, t) }

    /// ∫ smoothstep from `at` over `over` seconds, at `t`: for speeds that change gently.
    static func eased(_ t: Double, _ at: Double, _ over: Double) -> Double {
        let x = (t - at) / over
        return over * (x <= 0 ? 0 : x < 1 ? x * x * x - x * x * x * x / 2 : x - 0.5)
    }

    /// How much of the drop's light the stone has taken in: nothing as it strikes, then growing evenly through "Aum"
    /// as its trail fades down the beam into the stone.
    static func intake(_ c: ChantTimeline.Cycle, t: Double) -> Double {
        smoothstep(c.aum, c.namah + 0.5, t)
    }

    /// The aura's charge, the light about the stone: it builds as the drop's light feeds it and swells through "Namah"
    /// to its peak; then it settles back as "Shivaya" opens the universe about it, and calms in the exhale.
    static func charge(_ c: ChantTimeline.Cycle, t: Double) -> Double {
        let taken: Double = 0.35 * intake(c, t: t)
        let swell: Double = 0.65 * smoothstep(c.namah - 0.3, c.namah + 0.7 * (c.shivaya - c.namah), t)
        let settled: Double = 1 - 0.5 * smoothstep(c.shivaya - 0.2, c.shivaya + 1.5, t)
        return (taken + swell) * settled * (1 - smoothstep(c.voiceEnd - 0.3, c.voiceEnd + 2.5, t))
    }

    /// Frame 4's vibrant glow about the stone, spreading out from its foot through "Namah" (0 … 1), and drawn back in
    /// as the universe collapses.
    static func glowing(_ c: ChantTimeline.Cycle, t: Double, folded: Double) -> Double {
        smoothstep(c.namah - 0.45, c.shivaya, t) * (1 - fold(c, t: t, folded: folded))
    }

    /// The universe to the fore from "Shivaya" on (0 … 1): brighter among the clouds, softer close about the stone.
    /// It stays so as the universe collapses (the softened light about the stone must not flare back as it goes).
    static func cosmos(_ c: ChantTimeline.Cycle, t: Double) -> Double {
        smoothstep(c.shivaya, c.shivaya + 1.5, t)
    }

    /// The aura's clock: seconds since "Aum", running 1.6× through "Namah", 2× at the peak, back to 1× as it calms.
    static func energy(_ c: ChantTimeline.Cycle, t: Double) -> Double {
        (t - c.aum) + 0.6 * eased(t, c.namah, max(c.shivaya - c.namah, 0.3)) + 0.4 * eased(t, c.shivaya, 1.0)
            - 1.0 * eased(t, c.voiceEnd, 3.0)
    }

    /// The expansion gathers pace like this power of time until "Shivaya": its acceleration growing all the while.
    static let gathering = AumTuning.current.timings.gathering
    /// After "Shivaya" it bursts on for a moment, then slows with this time constant (s): it is nearly all out about
    /// 1.5 s after "Shivaya", and lives through the rest of the held vowel.
    static let slowing = AumTuning.current.timings.slowing
    /// The collapse slows as (1 − its course) to this power: quick at first, slowing slowly into darkness.
    static let settling = AumTuning.current.timings.settling
    /// The collapse gathers its full pace in this long (s): quick, yet no jolt as it turns.
    static let turning = AumTuning.current.timings.turning

    /// When the expansion is at its fullest and turns to collapse: as the voice ends.
    static func turn(_ c: ChantTimeline.Cycle) -> Double { c.voiceEnd - 0.2 }

    /// How much of the universe is seen at `t` (0 … 1): it stirs late in "Namah", gathering pace ever faster, its
    /// acceleration greatest exactly as "Shivaya" sounds; it bursts out for a moment longer and is nearly all out
    /// about 1.5 s later, then lives, still opening very slowly, through the held vowel to the turn as the voice ends.
    /// Then it collapses, quickly at first, slowing down slowly into darkness by `folded`.
    static func seen(_ c: ChantTimeline.Cycle, t: Double, folded: Double) -> Double {
        let a = c.namah, s = c.shivaya, top = turn(c)
        let lead = max(s - a, 0.5), rest = max(top - s, 1), k = gathering, T = slowing
        // its pace: a power of time until "Shivaya"; after it (1 + βτ)·e^(−τ/T) times the pace there, which carries
        // the same pace and acceleration on, peaks and dies away; scaled so it is whole at the turn
        let beta = k / lead + 1 / T
        func after(_ tau: Double) -> Double {
            let d = exp(-tau / T)
            return T * (1 - d) + beta * T * T * (1 - d * (1 + tau / T))
        }
        let pace = 1 / (lead / (k + 1) + after(rest))
        if t <= a { return 0 }
        if t <= s { return pace * lead / (k + 1) * pow((t - a) / lead, k + 1) }
        if t <= top { return pace * (lead / (k + 1) + after(t - s)) }
        return 1 - fold(c, t: t, folded: folded)
    }

    /// How far the universe has collapsed (0 … 1): from the turn, quickly at first, slowing slowly, done by `folded`.
    static func fold(_ c: ChantTimeline.Cycle, t: Double, folded: Double) -> Double {
        let top = turn(c), span = max(folded - top, 1)
        let y = (t - top) / span
        if y <= 0 { return 0 }
        if y >= 1 { return 1 }
        let on = turning / span
        let course = eased(y, 0, on) / (1 - on / 2)
        return 1 - pow(1 - course, settling)
    }

    /// The universe's spread (Kindle.metal's stage 0.55 … 1.2) at which this much of it is seen on the screen: what is
    /// seen, how far its light reaches and how much of it there is, does not follow the spread evenly (its light comes
    /// in a burst, and past ~0.85 it has filled the screen), so the pace is set in what is seen and turned back into
    /// spread here. Measured from rendered frames.
    /// (Its first knot starts the spread below the universe's first light, so the glow running ahead of its front
    /// comes in gently, never in a frame; and the knots are joined by a smooth monotone curve, so the spread never
    /// changes pace with a jolt.)
    static let spreadAt: [Double] = [0.45, 0.55, 0.60, 0.65, 0.70, 0.75, 0.80, 0.85, 0.90, 0.95, 1.00, 1.05, 1.10, 1.15,
                                     1.20]
    static let seenAt: [Double] = [0.000, 0.060, 0.144, 0.339, 0.551, 0.746, 0.881, 0.932, 0.958, 0.975, 0.986, 0.993,
                                   0.997, 0.998, 1.000]
    /// The curve's slope at each knot (Fritsch–Carlson: monotone, no overshoot).
    static let spreadSlope: [Double] = {
        let x = seenAt, y = spreadAt, n = x.count
        let h = (0..<n - 1).map { x[$0 + 1] - x[$0] }
        let d = (0..<n - 1).map { (y[$0 + 1] - y[$0]) / h[$0] }
        var m = [Double](repeating: 0, count: n)
        m[0] = d[0]; m[n - 1] = d[n - 2]
        for k in 1..<n - 1 where d[k - 1] * d[k] > 0 {
            let w1 = 2 * h[k] + h[k - 1], w2 = h[k] + 2 * h[k - 1]
            m[k] = (w1 + w2) / (w1 / d[k - 1] + w2 / d[k])
        }
        return m
    }()

    static func spread(seen v: Double) -> Double {
        let first = 0.01                                  // the spread rises unseen to the curve's start
        if v <= 0 { return 0 }
        if v < first { return spreadAt[0] * v / first }
        let v = min(v, 1)
        var i = 1
        while i < seenAt.count - 1 && seenAt[i] < v { i += 1 }
        let x0 = i == 1 ? first : seenAt[i - 1], x1 = seenAt[i], h = x1 - x0
        let f = min(max((v - x0) / h, 0), 1)
        let y0 = spreadAt[i - 1], y1 = spreadAt[i], m0 = spreadSlope[i - 1] * h, m1 = spreadSlope[i] * h
        let f2 = f * f, f3 = f2 * f
        return (2 * f3 - 3 * f2 + 1) * y0 + (f3 - 2 * f2 + f) * m0 + (-2 * f3 + 3 * f2) * y1 + (f3 - f2) * m1
    }

    /// The words, one at a time in one place: each gathers out of light as it is sung and has dissolved, drifting
    /// up, by the moment the next sounds, so two are never legible at once; "Shivaya" stays through the held vowel
    /// and goes with the exhale.
    static func words(_ c: ChantTimeline.Cycle, t: Double) -> [SIMD4<Float>] {
        let spans: [(on: Double, off: Double, fade: Double)] = [
            (c.aum, c.namah - 0.45, 0.5), (c.namah, c.shivaya - 0.45, 0.5), (c.shivaya, c.voiceEnd - 0.5, 2.5),
        ]
        return spans.map { s in
            let formed: Double = smoothstep(s.on - 0.1, s.on + 0.8, t)
            let line: Double = smoothstep(s.on + 0.1, s.on + 0.9, t)
            let gone: Double = smoothstep(s.off, s.off + s.fade, t)
            return SIMD4(Float(formed), Float(gone), Float(line), 0)
        }
    }
}
