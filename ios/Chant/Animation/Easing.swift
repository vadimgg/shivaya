/// 0 before `a`, 1 after `b`, easing smoothly between (as Metal's `smoothstep`).
func smoothstep(_ a: Double, _ b: Double, _ x: Double) -> Double {
    let t = min(max((x - a) / (b - a), 0), 1)
    return t * t * (3 - 2 * t)
}
