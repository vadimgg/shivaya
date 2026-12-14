package app.chant.aumnamahshivaya.testing

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.KailashChoreography
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.PlaybackClock
import app.chant.aumnamahshivaya.session.SessionDisplay
import app.chant.aumnamahshivaya.session.SessionPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.lang.reflect.Proxy

/**
 * ChantControls whose every member goes to `handle` (the member's name, its arguments), the screens' states being
 * tested through only the few members they use.
 */
internal fun controlsProxy(handle: (name: String, args: List<Any?>) -> Any?): ChantControls =
    Proxy.newProxyInstance(
        ChantControls::class.java.classLoader, arrayOf(ChantControls::class.java),
    ) { _, method, args -> handle(method.name, args.orEmpty().toList()) } as ChantControls

/** ChantControls asked nothing: the first request fails, naming itself and `asker`. */
internal fun unusedControls(asker: String = "the controls"): ChantControls =
    controlsProxy { name, _ -> error("$name not asked of $asker") }

/** The session's start screen, as far as the change of chant reads it and asks of it: its chant, selected as asked. */
internal class FakeControls(chant: Chant) : ChantControls {
    val selected = mutableListOf<Chant>()

    override val phase = MutableStateFlow<ChantSession.Phase>(setup(chant))
    override val clock: StateFlow<PlaybackClock?> = MutableStateFlow(null)
    override val elapsed = 0.0
    override val kailash: StateFlow<KailashChoreography?> = MutableStateFlow(null)
    override val afterChant = ChantPreferences.AfterChant.SHANTI

    override fun selectChant(chant: Chant) {
        selected += chant
        phase.value = setup(chant)
    }

    private fun setup(chant: Chant) = ChantSession.Phase.Setup(
        SessionPlan(
            chant, SessionPlan.Measure.ROUNDS, ChantPreferences.LengthOptions.ROUNDS_OR_MINUTES, emptyMap(),
            mapOf(SessionPlan.Measure.ROUNDS to listOf(108), SessionPlan.Measure.MINUTES to listOf(15)),
        ),
        ChantSession.Readiness.Loading, ChantPreferences.Visuals.Throughout, ChantPreferences.AfterChant.SHANTI,
    )

    override fun display(at: Double): SessionDisplay.Sample = unused()
    override fun sampleLevel(): Double = unused()
    override fun limit(plan: SessionPlan, target: SessionPlan.Target): SessionPlan.Limit? = unused()
    override fun selectMeasure(measure: SessionPlan.Measure) = unused()
    override fun selectTarget(target: SessionPlan.Target) = unused()
    override fun addChoice(count: Int) = unused()
    override fun changeChoice(old: Int, to: Int) = unused()
    override fun removeChoice() = unused()
    override fun selectVisuals(visuals: ChantPreferences.Visuals) = unused()
    override fun selectLengthOptions(options: ChantPreferences.LengthOptions) = unused()
    override fun selectAfterChant(afterChant: ChantPreferences.AfterChant) = unused()
    override fun begin() = unused()
    override fun pause(runId: Long): Boolean = unused()
    override fun resume(runId: Long): Boolean = unused()
    override fun stop(runId: Long) = unused()
    override fun returnHome() = unused()
    override fun choose(mode: SessionDisplay.Mode) = unused()

    private fun unused(): Nothing = error("not asked of the start screen's change")
}
