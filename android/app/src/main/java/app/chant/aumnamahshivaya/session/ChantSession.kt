package app.chant.aumnamahshivaya.session

import androidx.annotation.MainThread
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.ChantTimeline
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashChoreography
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The chant, as iOS's ChantSession: the plan chosen on the start screen (SessionPlan, from ChantPreferences) and the
 * session's phases: setup, starting (Android waits for the player), playing, paused, stopping, closing. The service owns
 * one session; commands, player events and the phase's updates all use the main thread. The screens read it and ask of it
 * through ChantControls (the phase as state, the recording's clock, Shiva's choreography), as iOS's call the session.
 */
@MainThread
internal class ChantSession(
    private val player: ChantPlayer,
    private val preferences: ChantPreferences,
    /** The wall clock, in milliseconds since 1970: when a session finished. */
    private val now: () -> Long = System::currentTimeMillis,
) : ChantControls, ChantPlaybackHandler {
    /** A session's plan, fixed at Begin. */
    data class Run(
        val id: Long,
        val chant: Chant,
        val timeline: ChantTimeline,
        val limit: SessionPlan.Limit?,
        val visuals: ChantPreferences.Visuals,
    ) {
        fun recited(at: Double): Int {
            val count = timeline.started(at)
            return limit?.let { minOf(count, it.count) } ?: count
        }
    }

    /**
     * A finished session: its chant, rounds and length, and when it finished (the wall clock, in milliseconds since
     * 1970), which the meditation timer counts up from.
     */
    data class Result(val chant: Chant, val count: Int, val seconds: Double, val finishedAt: Long)

    sealed interface Phase {
        /** Which screen it shows, for the cross-fade between them (iOS: the session's `screen.kind`). */
        val screenKind: ScreenKind
            get() = when (this) {
                is Setup -> ScreenKind.SETUP
                is Live -> ScreenKind.CHANTING
                is Closing -> ScreenKind.CLOSING
            }

        /** Paused only while a session is held; playing otherwise (starting and stopping too, as iOS's). */
        val playback: Playback get() = if (this is Paused) Playback.PAUSED else Playback.PLAYING

        /**
         * The start screen: its plan (with Settings' length options), whether it can begin, and what Settings shows of
         * the rest: the visuals and what follows the chant.
         */
        data class Setup(
            val plan: SessionPlan,
            val readiness: Readiness,
            val visuals: ChantPreferences.Visuals,
            val afterChant: ChantPreferences.AfterChant,
        ) : Phase

        /** A session under way, from Begin until it stops: its run (iOS's `phase.live`). */
        sealed interface Live : Phase {
            val run: Run
        }

        /** Begun, waiting for the player to report it is playing. */
        data class Starting(override val run: Run) : Live

        data class Playing(override val run: Run) : Live

        /** Paused, and why it couldn't resume, if it just failed to (iOS: playbackFailure). */
        data class Paused(override val run: Run, val failure: PlaybackFailure? = null) : Live

        /** Stopped by the listener, fading away. */
        data class Stopping(override val run: Run) : Live

        data class Closing(val result: Result) : Phase
    }

    /** Which of the three screens the app shows: the start screen, a session, or the end (iOS: Screen.Kind). */
    enum class ScreenKind { SETUP, CHANTING, CLOSING }

    /** Whether the start screen can begin: its timings still loading, ready, or unavailable for this chant. */
    sealed interface Readiness {
        data object Loading : Readiness

        /** Ready: the plan's limit (null when it loops until stopped), and why the last session stopped, if it failed. */
        data class Ready(val limit: SessionPlan.Limit?, val failure: PlaybackFailure? = null) : Readiness

        data class Unavailable(val failure: PlaybackFailure) : Readiness
    }

    private var timelines: Map<Chant, ChantTimeline>? = null
    private var aum: AumTuning? = null
    private var nextRunId = 0L
    private var display: SessionDisplay? = null

    private val state = MutableStateFlow<Phase>(preferences.result?.let(Phase::Closing) ?: setup())
    private val preparedKailash = MutableStateFlow<KailashChoreography?>(null)

    /** Where the session stands, as state the screens read. */
    override val phase: StateFlow<Phase> = state.asStateFlow()

    /**
     * The recording's latest clock (the player's: published on each tick and on play, pause and stop; null with no
     * recording), which the screens carry to their frames.
     */
    override val clock: StateFlow<PlaybackClock?> get() = player.clock

    /** Shiva Shiva's choreography, built once with the timelines (`prepare`; null until then, or if it can't be). */
    override val kailash: StateFlow<KailashChoreography?> = preparedKailash.asStateFlow()

    /** What follows the chant on the closing screen (iOS: preferences.afterChant). */
    override val afterChant: ChantPreferences.AfterChant get() = preferences.afterChant

    /** The plan, from what is saved (ChantPreferences); a change to it is saved, only what changed. */
    val plan: SessionPlan
        get() = SessionPlan(
            preferences.chant, preferences.pickedMeasure, preferences.lengthOptions, preferences.chosenCounts,
            preferences.choices,
        )

    /**
     * The timings, Aum's numbers and Shiva's choreography, once loaded (the service reads them off the main thread): the start screen
     * can begin, and then the choreography is published.
     */
    fun prepare(loaded: Map<Chant, ChantTimeline>, aum: AumTuning, kailash: KailashChoreography? = null) {
        timelines = loaded
        this.aum = aum
        if (state.value is Phase.Setup) update(setup())
        preparedKailash.value = kailash
    }

    // The plan

    override fun selectChant(chant: Chant) = edit(plan.copy(chant = chant))

    override fun selectMeasure(measure: SessionPlan.Measure) = edit(plan.withMeasure(measure))

    override fun selectTarget(target: SessionPlan.Target) {
        val checked = when (target) {
            is SessionPlan.Target.Finite -> SessionPlan.Target.Finite(target.count.coerceIn(plan.measure.range))
            SessionPlan.Target.Loop -> target
        }
        edit(plan.withTarget(checked))
    }

    /** Offers `count` among the current measure's counts and chooses it (the count panel's ADD). */
    override fun addChoice(count: Int) = edit(plan.addChoice(count))

    /** Puts `to` in place of `old` among the current measure's counts and chooses it (the count panel's SAVE). */
    override fun changeChoice(old: Int, to: Int) = edit(plan.changeChoice(old, to))

    /** Takes the chosen count off the list (the count panel's REMOVE). */
    override fun removeChoice() = edit(plan.removeChoice())

    /**
     * What `target` would come to in `plan`'s chant's recording, in its measure: its rounds, length and fade (null for
     * the loop, and until the timings are loaded). Each plan its own chant's, so the start screen's outgoing controls
     * keep theirs while the chant changes.
     */
    override fun limit(plan: SessionPlan, target: SessionPlan.Target): SessionPlan.Limit? =
        timelines?.get(plan.chant)?.let { plan.limit(target, it) }

    override fun selectVisuals(visuals: ChantPreferences.Visuals) {
        if (state.value !is Phase.Setup || visuals == preferences.visuals) return
        preferences.visuals = visuals
        update(setup())
    }

    /** Settings → Length: which measures the start screen offers. */
    override fun selectLengthOptions(options: ChantPreferences.LengthOptions) {
        if (state.value !is Phase.Setup || options == preferences.lengthOptions) return
        preferences.lengthOptions = options
        update(setup())
    }

    /** Settings → Meditation timer: what follows the chant on the closing screen. */
    override fun selectAfterChant(afterChant: ChantPreferences.AfterChant) {
        if (state.value !is Phase.Setup || afterChant == preferences.afterChant) return
        preferences.afterChant = afterChant
        update(setup())
    }

    private fun edit(updated: SessionPlan) {
        val current = plan
        if (state.value !is Phase.Setup || updated == current) return
        if (updated.chant != current.chant) preferences.chant = updated.chant
        if (updated.pickedMeasure != current.pickedMeasure) preferences.pickedMeasure = updated.pickedMeasure
        if (updated.chosenCounts != current.chosenCounts) preferences.chosenCounts = updated.chosenCounts
        if (updated.lists != current.lists) preferences.choices = updated.lists
        update(setup())
    }

    // The session's screen

    /** What the screen shows of the picture at `at` (the visuals, with no session under way). */
    override fun display(at: Double): SessionDisplay.Sample = display?.sample(at) ?: SessionDisplay.Sample()

    /** Smoothed loudness of the voice right now, 0…1, for the sky to follow (iOS: recording.sampleLevel()). */
    override fun sampleLevel(): Double = player.sampleLevel()

    /**
     * Elapsed session time as heard, in seconds (iOS: elapsed): the recording's clock read now, its repeats included;
     * the result's seconds while closing; 0 otherwise.
     */
    override val elapsed: Double
        get() = player.clock.value?.elapsedAt(System.nanoTime())
            ?: (state.value as? Phase.Closing)?.result?.seconds
            ?: 0.0

    /** The listener chooses the visuals, stillness or dimming from now on this session. */
    override fun choose(mode: SessionDisplay.Mode) {
        when (state.value) {
            is Phase.Playing, is Phase.Paused, is Phase.Stopping -> display?.choose(mode, elapsed)
            else -> Unit
        }
    }

    // Control

    override fun begin() {
        val setup = state.value as? Phase.Setup ?: return
        if (setup.readiness !is Readiness.Ready) return
        val plan = setup.plan
        val timeline = timelines?.get(plan.chant) ?: return
        val aum = aum ?: return
        val run = Run(++nextRunId, plan.chant, timeline, plan.limit(plan.target, timeline), preferences.visuals)
        display = SessionDisplay(run, aum.timings)
        update(Phase.Starting(run))
        player.start(run)
    }

    /** Pauses run `runId`, if it is the one playing: whether it asked the player to. */
    override fun pause(runId: Long): Boolean {
        if (live(runId) !is Phase.Playing) return false
        player.pause()
        return true
    }

    /**
     * Resumes run `runId`, if it is the one paused: whether it asked the player to. If the player is refused the audio
     * (another app holds it, as during a call), it reports so (PlaybackEvent.Refused) and the session stays paused and
     * says so, as iOS's.
     */
    override fun resume(runId: Long): Boolean {
        if (live(runId) !is Phase.Paused) return false
        player.resume()
        return true
    }

    /** Ends run `runId` and returns to the start, with a short fade if it is playing; if it is still under way. */
    override fun stop(runId: Long) {
        val run = live(runId)?.run ?: return
        update(Phase.Stopping(run))
        player.stop()
    }

    override fun returnHome() {
        if (state.value is Phase.Closing) update(setup())
    }

    // Pause and resume from outside the app's screen: the notification, the lock screen, headphones

    override fun perform(action: ChantPlaybackAction, run: Long?): ChantPlaybackOutcome {
        val current = (state.value as? Phase.Live)?.run ?: return ChantPlaybackOutcome.NOTHING_PLAYING
        if (run != null && run != current.id) return ChantPlaybackOutcome.NOTHING_PLAYING
        val done = when (action) {
            ChantPlaybackAction.PAUSE -> pause(current.id)
            ChantPlaybackAction.RESUME -> resume(current.id)
        }
        return if (done) ChantPlaybackOutcome.DONE else ChantPlaybackOutcome.REFUSED
    }

    override val nextAction: ChantPlaybackAction?
        get() = when (state.value) {
            is Phase.Playing -> ChantPlaybackAction.PAUSE
            is Phase.Paused -> ChantPlaybackAction.RESUME
            is Phase.Setup, is Phase.Starting, is Phase.Stopping, is Phase.Closing -> null
        }

    // The player's reports

    /** What run `runId`'s player reports as it goes on. (While stopping, the fade decides: nothing changes.) */
    fun onPlaybackEvent(runId: Long, event: PlaybackEvent) {
        val current = live(runId) ?: return
        val run = current.run
        when (event) {
            PlaybackEvent.Playing -> update(Phase.Playing(run))
            // paused already: a failure to resume stays until it plays again
            PlaybackEvent.Paused -> if (current !is Phase.Paused) update(Phase.Paused(run))
            // refused the audio (a call under way): at Begin it stays on the start screen and lets the recording go,
            // as iOS's begin(); on a resume it stays paused and says so
            PlaybackEvent.Refused -> if (current is Phase.Starting) {
                end(setup(PlaybackFailure.COULD_NOT_START))
                player.stop()
            } else {
                update(Phase.Paused(run, PlaybackFailure.COULD_NOT_RESUME))
            }
            // an interruption pauses the chant, which stays paused once it is over (as iOS's SystemPlayback)
            PlaybackEvent.Interrupted -> if (current is Phase.Starting || current is Phase.Playing) player.pause()
        }
    }

    /**
     * Run `runId`'s recording ended: complete if it played through its last recitation's end, and otherwise failed.
     * (While stopping, the fade decides: back to the start, with no word.)
     */
    fun onPlaybackEnded(runId: Long, how: ChantPlayer.End) {
        val current = live(runId, orStopping = true) ?: return
        val run = current.run
        if (current is Phase.Stopping) return end(setup())
        when (how) {
            is ChantPlayer.End.Played -> {
                val limit = run.limit
                if (limit != null && how.through >= limit.fadeAt) {
                    // finished at its end, which may have been a moment ago
                    val overran = (how.through - limit.endTime).coerceAtLeast(0.0)
                    val finishedAt = now() - (overran * 1_000).toLong()
                    end(Phase.Closing(Result(run.chant, limit.count, minOf(how.through, limit.endTime), finishedAt)))
                } else {
                    end(setup(PlaybackFailure.ENDED_EARLY))
                }
            }
            ChantPlayer.End.CueMismatch -> end(setup(PlaybackFailure.CUE_MISMATCH))
            ChantPlayer.End.Failed, ChantPlayer.End.Stopped ->
                end(setup(if (current is Phase.Starting) PlaybackFailure.COULD_NOT_START else PlaybackFailure.INTERRUPTED))
        }
    }

    // Debug

    /**
     * Debug (DebugLaunch), at launch, before the start screen shows: opens on its chant and measure (the loop), as
     * iOS's session does as it is made.
     */
    fun debugPlan(chant: Chant?, loop: SessionPlan.Measure?) {
        if (state.value !is Phase.Setup) return
        chant?.let(::selectChant)
        loop?.let {
            selectMeasure(it)
            selectTarget(SessionPlan.Target.Loop)
        }
    }

    /**
     * Debug (DebugLaunch), once the timings are loaded, on the start screen: opens the closing screen with its count,
     * begins and holds the session's screen still at a moment (`freeze`), or begins and jumps into the recording (silent
     * if muted). The service pauses a moment later, if it asks.
     */
    fun debugAutostart(closing: Int?, freeze: Double?, autostart: Double?, muted: Boolean) {
        if (state.value !is Phase.Setup) return
        if (closing != null) {
            val timeline = timelines?.get(plan.chant) ?: return
            update(Phase.Closing(Result(plan.chant, closing, timeline.duration(count = closing), now())))
        } else if (freeze != null) {
            begin()
            if (state.value is Phase.Starting) player.freeze(freeze)
        } else if (autostart != null) {
            begin()
            if (state.value is Phase.Starting) {
                player.jump(autostart.coerceAtLeast(0.0), if (muted) 0f else 1f)
            }
        }
    }

    /**
     * The session under way, if it is run `runId`'s and isn't stopping (with `orStopping`, stopping too): what a request
     * or a report naming its run may act on.
     */
    private fun live(runId: Long, orStopping: Boolean = false): Phase.Live? {
        val live = state.value as? Phase.Live ?: return null
        return live.takeIf { it.run.id == runId && (orStopping || it !is Phase.Stopping) }
    }

    /** The run is over: its display goes with it. */
    private fun end(next: Phase) {
        display = null
        update(next)
    }

    /** The start screen for the current plan: loading, ready (with the last failure, if any), or unavailable. */
    private fun setup(failure: PlaybackFailure? = null): Phase.Setup {
        val plan = plan
        val readiness = when (val timeline = timelines?.let { it[plan.chant] }) {
            null -> if (timelines == null) Readiness.Loading else Readiness.Unavailable(PlaybackFailure.TIMINGS)
            else -> Readiness.Ready(plan.limit(plan.target, timeline), failure)
        }
        return Phase.Setup(plan, readiness, preferences.visuals, preferences.afterChant)
    }

    private fun update(next: Phase) {
        if (next == state.value) return
        // the closing screen's result is kept until Return
        when (next) {
            is Phase.Closing -> preferences.result = next.result
            is Phase.Setup -> if (preferences.result != null) preferences.result = null
            else -> Unit
        }
        state.value = next
    }
}
