package app.chant.aumnamahshivaya.testing

import app.chant.aumnamahshivaya.session.ChantPlayer
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.PlaybackClock
import kotlinx.coroutines.flow.MutableStateFlow

/** A ChantPlayer that only records what it is asked: the run started, and how often it was paused, resumed, stopped. */
internal class PlayerSpy : ChantPlayer {
    override val clock = MutableStateFlow<PlaybackClock?>(null)
    var run: ChantSession.Run? = null
    var pauses = 0
    override fun start(run: ChantSession.Run) {
        this.run = run
    }
    override fun pause() {
        pauses++
    }
    var resumes = 0
    override fun resume() {
        resumes++
    }
    var stops = 0
    override fun stop() {
        stops++
    }
    var jump: Pair<Double, Float>? = null
    override fun jump(to: Double, volume: Float) {
        jump = to to volume
    }
    var frozenAt: Double? = null
    override fun freeze(at: Double) {
        frozenAt = at
    }
    override fun sampleLevel(): Double = 0.0
}
