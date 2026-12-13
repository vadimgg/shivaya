package app.chant.aumnamahshivaya.playback

import androidx.media3.common.C
import app.chant.aumnamahshivaya.MemoryPreferences
import app.chant.aumnamahshivaya.TestTimelines
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState.Phase
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.SessionPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the lock screen and the notifications show of a session, in iOS's card's words, and the system's times. */
class LockScreenTest {
    private val finite = ChantActivityAttributes(Chant.AUM_NAMAH_SHIVAYA, run = 7, total = 108)
    private val looping = ChantActivityAttributes(Chant.SHIVA_SHIVA, run = 8, total = null)

    @Test
    fun eachPhaseInTheCardsWords() {
        assertEquals("27 of 108 rounds", ContentState(Phase.Chanting(1_800.0), 27).line(finite))
        assertEquals("chanting · 1 round", ContentState(Phase.Chanting(null), 1).line(looping))
        assertEquals("28:14 paused · 27 of 108 rounds", ContentState(Phase.Paused(1_694.0, 1_800.0), 27).line(finite))
        assertEquals("1:04:12 paused · 27 rounds", ContentState(Phase.Paused(3_852.0, null), 27).line(looping))
        assertEquals("in meditation · 108 rounds · Shanti", ContentState(Phase.Meditating(0), 108).line(finite))
        assertEquals("21:04 chanted · 108 rounds · Shanti", ContentState(Phase.Complete(1_263.6), 108).line(finite))
        assertEquals("1 round · Shanti", ContentState(Phase.Complete(9.0), 1).roundsLine(finite))
    }

    @Test
    fun theSystemsProgressIsTheSessionsNotTheLoopFiles() {
        assertEquals(1_800_000_000L, SystemPlayback.durationUs(1_800.0))
        assertEquals("looping: no duration", C.TIME_UNSET, SystemPlayback.durationUs(null))
        assertEquals("past the loop file's 134 s", 400_250L, SystemPlayback.positionMs(400.25, 1_800.0))
        assertEquals("within its length", 1_800_000L, SystemPlayback.positionMs(1_801.0, 1_800.0))
        assertEquals(5_000_000L, SystemPlayback.positionMs(5_000.0, null))
        assertEquals(0L, SystemPlayback.positionMs(-1.0, null))
        assertEquals(1_800.0, SystemPlayback.length(Phase.Paused(3.0, 1_800.0)))
        assertNull(SystemPlayback.length(Phase.Complete(3.0)))
    }

    @Test
    fun aSessionUnderWayCountsDownOrHoldsWhatIsLeft() {
        val run = ChantSession.Run(
            7, Chant.SHIVA_SHIVA, TestTimelines.shiva, SessionPlan.Limit(3, 60.0, 58.0),
            ChantPreferences.Visuals.Throughout,
        )
        val attributes = ChantActivityAttributes(Chant.SHIVA_SHIVA, 7, 3)
        assertEquals(
            attributes to ContentState(Phase.Chanting(60.0), 2),
            ChantLiveActivity.presented(ChantSession.Phase.Playing(run), 25.0),
        )
        assertEquals(
            attributes to ContentState(Phase.Paused(35.0, 60.0), 2),
            ChantLiveActivity.presented(ChantSession.Phase.Paused(run), 25.0),
        )
        val loop = run.copy(limit = null)
        assertEquals(
            ContentState(Phase.Paused(125.0, null), 7),
            ChantLiveActivity.presented(ChantSession.Phase.Paused(loop), 125.0).second,
        )
    }

    /** What the lock screen was asked to show, in order. */
    private class SpyDisplay : ChantLiveActivity.Display {
        val shown = mutableListOf<String>()

        override fun showSession(attributes: ChantActivityAttributes, state: ContentState, elapsed: () -> Double) {
            shown += "session ${attributes.run}: ${state.line(attributes)}"
        }

        override fun clearSession() {
            shown += "clear session"
        }

        override fun showEnded(attributes: ChantActivityAttributes, state: ContentState, lingering: Long) {
            shown += "ended ${attributes.run}: ${state.line(attributes)} for ${lingering / 60_000} min"
        }

        override fun clearEnded() {
            shown += "clear ended"
        }
    }

    private val run = ChantSession.Run(
        7, Chant.SHIVA_SHIVA, TestTimelines.shiva, SessionPlan.Limit(3, 60.0, 58.0), ChantPreferences.Visuals.Throughout,
    )
    private val result = ChantSession.Result(Chant.SHIVA_SHIVA, 3, 60.0, finishedAt = 0L)
    private val setup = ChantSession.Phase.Setup(
        SessionPlan(
            Chant.SHIVA_SHIVA, SessionPlan.Measure.ROUNDS, ChantPreferences.LengthOptions.ROUNDS_OR_MINUTES, emptyMap(),
            mapOf(SessionPlan.Measure.ROUNDS to listOf(3), SessionPlan.Measure.MINUTES to listOf(5)),
        ),
        ChantSession.Readiness.Loading, ChantPreferences.Visuals.Throughout, ChantPreferences.AfterChant.SHANTI,
    )

    private fun liveActivity(
        display: SpyDisplay,
        initial: ChantSession.Phase = setup,
        afterChant: ChantPreferences.AfterChant = ChantPreferences.AfterChant.SHANTI,
        elapsed: Double = 25.0,
    ): ChantLiveActivity {
        val preferences = ChantPreferences(MemoryPreferences()).also { it.afterChant = afterChant }
        return ChantLiveActivity(display, preferences, { elapsed }, initial)
    }

    @Test
    fun aSessionIsSentOnlyWhenItChanges() {
        val display = SpyDisplay()
        val live = liveActivity(display)
        live.follow(ChantSession.Phase.Playing(run))
        live.follow(ChantSession.Phase.Playing(run))
        live.follow(ChantSession.Phase.Paused(run))
        assertEquals(
            listOf("clear ended", "session 7: 2 of 3 rounds", "session 7: 0:35 paused · 2 of 3 rounds"),
            display.shown,
        )
    }

    @Test
    fun aNewRunEndsTheOldOnesFirst() {
        val display = SpyDisplay()
        val live = liveActivity(display, initial = ChantSession.Phase.Playing(run))
        live.follow(ChantSession.Phase.Playing(run))
        display.shown.clear()
        live.follow(ChantSession.Phase.Playing(run.copy(id = 8)))
        assertEquals(listOf("clear session", "clear ended", "session 8: 2 of 3 rounds"), display.shown)
    }

    @Test
    fun theChosenAfterChantPicksWhatLingersAndForHowLong() {
        val shanti = SpyDisplay()
        liveActivity(shanti).apply {
            follow(ChantSession.Phase.Playing(run))
            follow(ChantSession.Phase.Closing(result))
        }
        assertEquals(listOf("clear session", "ended 7: 1:00 chanted · 3 rounds · Shanti for 15 min"), shanti.shown.takeLast(2))
        val meditation = SpyDisplay()
        liveActivity(meditation, afterChant = ChantPreferences.AfterChant.MEDITATION_TIMER).apply {
            follow(ChantSession.Phase.Playing(run))
            follow(ChantSession.Phase.Closing(result))
        }
        assertEquals("ended 7: in meditation · 3 rounds · Shanti for 60 min", meditation.shown.last())
    }

    @Test
    fun aClosingReachedWithoutASessionShownLeavesNothing() {
        val display = SpyDisplay()
        liveActivity(display).follow(ChantSession.Phase.Closing(result))
        assertEquals(listOf("clear ended"), display.shown)
    }

    @Test
    fun aClosingKeptFromBeforeKeepsItsNotificationUntilSetup() {
        val display = SpyDisplay()
        val live = liveActivity(display, initial = ChantSession.Phase.Closing(result))
        live.follow(ChantSession.Phase.Closing(result))
        assertEquals(emptyList<String>(), display.shown)
        live.follow(setup)
        assertEquals(listOf("clear session", "clear ended"), display.shown)
        live.follow(setup)
        assertEquals("taken away once", 2, display.shown.size)
    }
}
