package app.chant.aumnamahshivaya.session

import androidx.annotation.MainThread
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.KailashChoreography
import kotlinx.coroutines.flow.StateFlow

/**
 * What the screens can read and ask of the chant, named as iOS's ChantSession members: ChantSession implements it, as
 * iOS's screens call the session directly, and the playback service's binder hands the screens its session through it.
 * The screens read the phase and the clock as state (each frame, as iOS's TimelineView reads the session), and playback
 * requests name their run, so a late tap can't act on a later session. On the main thread, as iOS's `@MainActor`.
 */
@MainThread
internal interface ChantControls {
    /** Where the session stands. */
    val phase: StateFlow<ChantSession.Phase>

    /** The recording's latest clock (null with no recording): extrapolate it with `PlaybackClock.elapsedAt`. */
    val clock: StateFlow<PlaybackClock?>

    /** Shiva Shiva's choreography, built once with the timelines (null until they are loaded, or if it can't be). */
    val kailash: StateFlow<KailashChoreography?>

    /** What follows the chant on the closing screen: Shanti alone, or the meditation timer. */
    val afterChant: ChantPreferences.AfterChant

    /**
     * The session's time right now, in seconds (iOS: session.elapsed; its one owner is ChantSession.elapsed): the clock
     * read at this moment, the result's seconds while closing, 0 otherwise.
     */
    val elapsed: Double

    /** What the session's screen shows of the picture at `at` seconds. */
    fun display(at: Double): SessionDisplay.Sample

    /** Smoothed loudness of the voice right now, 0…1, for the sky to follow (read once a frame); 0 with no recording. */
    fun sampleLevel(): Double

    /** What `target` would come to in `plan`'s chant's recording, in its measure (null for the loop, or loading). */
    fun limit(plan: SessionPlan, target: SessionPlan.Target): SessionPlan.Limit?

    fun selectChant(chant: Chant)
    fun selectMeasure(measure: SessionPlan.Measure)
    fun selectTarget(target: SessionPlan.Target)
    fun addChoice(count: Int)
    fun changeChoice(old: Int, to: Int)
    fun removeChoice()
    fun selectVisuals(visuals: ChantPreferences.Visuals)
    fun selectLengthOptions(options: ChantPreferences.LengthOptions)
    fun selectAfterChant(afterChant: ChantPreferences.AfterChant)
    fun begin()

    /** Pauses run `runId`, if it is the one playing: whether it asked the player to (the screens needn't look). */
    fun pause(runId: Long): Boolean

    /** Resumes run `runId`, if it is the one paused: whether it asked the player to (the screens needn't look). */
    fun resume(runId: Long): Boolean

    fun stop(runId: Long)
    fun returnHome()
    fun choose(mode: SessionDisplay.Mode)
}
