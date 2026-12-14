package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState.Phase
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.testing.MemoryPreferences
import app.chant.aumnamahshivaya.testing.TestTimelines
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the lock screen is asked to show as the session changes, and when: sent once, replaced, lingering, cleared. */
class ChantLiveActivityTest {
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
