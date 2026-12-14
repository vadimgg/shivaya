package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.ChantSession.Readiness
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.testing.MemoryPreferences
import app.chant.aumnamahshivaya.testing.PlayerSpy
import app.chant.aumnamahshivaya.testing.Shared
import app.chant.aumnamahshivaya.testing.TestTimelines
import app.chant.aumnamahshivaya.testing.readiness
import app.chant.aumnamahshivaya.testing.sessionWith
import app.chant.aumnamahshivaya.testing.shivaPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Setup: the plan the start screen builds, and the settings and choices it saves, only from the start screen. */
class ChantSessionSetupTest {
    @Test
    fun theRunCapturesTheVisualsAtBegin() {
        val player = PlayerSpy()
        val session = sessionWith(player)
        session.selectVisuals(ChantPreferences.Visuals.Off)
        assertEquals(ChantPreferences.Visuals.Off, (session.phase.value as Phase.Setup).visuals)
        session.begin()
        assertEquals(ChantPreferences.Visuals.Off, player.run?.visuals)
    }

    @Test
    fun settingsLengthOptionsAreSavedAndShapeThePlanOnlyFromTheStartScreen() {
        val player = PlayerSpy()
        val store = MemoryPreferences()
        val session = sessionWith(player, store)
        session.selectLengthOptions(ChantPreferences.LengthOptions.MINUTES)
        val plan = (session.phase.value as Phase.Setup).plan
        assertEquals(ChantPreferences.LengthOptions.MINUTES, plan.lengthOptions)
        assertEquals(Measure.MINUTES, plan.measure)
        assertEquals(ChantPreferences.LengthOptions.MINUTES, ChantPreferences(store).lengthOptions)

        session.begin()
        session.selectLengthOptions(ChantPreferences.LengthOptions.ROUNDS)
        assertEquals("not during a session", ChantPreferences.LengthOptions.MINUTES, ChantPreferences(store).lengthOptions)
    }

    @Test
    fun settingsAfterChantIsSavedAndShownOnlyFromTheStartScreen() {
        val player = PlayerSpy()
        val store = MemoryPreferences()
        val session = sessionWith(player, store)
        assertEquals(ChantPreferences.AfterChant.SHANTI, (session.phase.value as Phase.Setup).afterChant)
        session.selectAfterChant(ChantPreferences.AfterChant.MEDITATION_TIMER)
        assertEquals(ChantPreferences.AfterChant.MEDITATION_TIMER, (session.phase.value as Phase.Setup).afterChant)
        assertEquals(ChantPreferences.AfterChant.MEDITATION_TIMER, ChantPreferences(store).afterChant)

        session.begin()
        session.selectAfterChant(ChantPreferences.AfterChant.SHANTI)
        assertEquals("not during a session", ChantPreferences.AfterChant.MEDITATION_TIMER, ChantPreferences(store).afterChant)
    }

    @Test
    fun countChoicesAreSavedOnlyFromTheStartScreen() {
        val store = MemoryPreferences()
        val session = sessionWith(PlayerSpy(), store)
        session.addChoice(500)
        val plan = (session.phase.value as Phase.Setup).plan
        assertEquals(Target.Finite(500), plan.target)
        assertTrue(Target.Finite(500) in plan.choices)
        assertTrue("500 among the rounds", 500 in ChantPreferences(store).choices.getValue(Measure.ROUNDS))
        assertTrue("only the changed list is saved", "minuteChoices" !in store.values)
        session.changeChoice(500, to = 600)
        session.removeChoice()
        assertEquals(ChantPreferences.defaultChoices[Measure.ROUNDS], ChantPreferences(store).choices[Measure.ROUNDS])
        assertEquals(Target.Finite(1008), (session.phase.value as Phase.Setup).plan.target)

        session.begin()
        session.addChoice(7)
        assertTrue("not during a session", 7 !in ChantPreferences(store).choices.getValue(Measure.ROUNDS))
    }

    @Test
    fun setupIsLoadingUntilTimingsArriveAndUnavailableWithoutThem() {
        val session = ChantSession(PlayerSpy(), shivaPreferences(MemoryPreferences()))
        assertEquals(Readiness.Loading, (session.phase.value as Phase.Setup).readiness)
        session.prepare(mapOf(Chant.AUM_NAMAH_SHIVAYA to TestTimelines.aum), Shared.aum)
        assertTrue((session.phase.value as Phase.Setup).readiness is Readiness.Unavailable)
        session.selectChant(Chant.AUM_NAMAH_SHIVAYA)
        assertTrue((session.phase.value as Phase.Setup).readiness is Readiness.Ready)
    }
}
