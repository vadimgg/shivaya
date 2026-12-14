package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.testing.Shared
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantPreferences.LengthOptions
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** As iOS's SessionPlanTests. */
class SessionPlanTest {
    private val aum = Shared.timeline("chant-loop")

    private fun plan(
        lengthOptions: LengthOptions = LengthOptions.ROUNDS_OR_MINUTES,
        measure: Measure = Measure.ROUNDS,
        chosen: Map<String, Int> = emptyMap(),
        rounds: List<Int> = listOf(11, 54, 108, 216),
        minutes: List<Int> = listOf(5, 15, 30),
    ) = SessionPlan(
        Chant.AUM_NAMAH_SHIVAYA, measure, lengthOptions, chosen, mapOf(Measure.ROUNDS to rounds, Measure.MINUTES to minutes),
    )

    @Test
    fun measureFollowsSettings() {
        assertEquals(Measure.MINUTES, plan(measure = Measure.MINUTES).measure)
        assertEquals("Settings offers rounds only", Measure.ROUNDS, plan(LengthOptions.ROUNDS, Measure.MINUTES).measure)
        assertEquals("Settings offers minutes only", Measure.MINUTES, plan(LengthOptions.MINUTES, Measure.ROUNDS).measure)
        val p = plan(LengthOptions.ROUNDS).withMeasure(Measure.MINUTES)
        assertEquals("the pick is kept for when both are offered again", Measure.MINUTES, p.pickedMeasure)
        assertEquals(Measure.ROUNDS, p.measure)
    }

    @Test
    fun targetPerChantAndMeasure() {
        assertEquals("the default rounds", Target.Finite(108), plan().target)
        assertEquals("the default minutes", Target.Finite(15), plan(measure = Measure.MINUTES).target)
        assertEquals(Target.Finite(54), plan(chosen = mapOf("aumNamahShivaya.rounds" to 54)).target)
        assertEquals(Target.Loop, plan(chosen = mapOf("aumNamahShivaya.rounds" to 0)).target)
        assertEquals("out of range", Target.Finite(108), plan(chosen = mapOf("aumNamahShivaya.rounds" to 20_000)).target)
        assertEquals("the other chant's", Target.Finite(108), plan(chosen = mapOf("shivaShiva.rounds" to 54)).target)
        var p = plan().withTarget(Target.Loop)
        assertEquals(mapOf("aumNamahShivaya.rounds" to 0), p.chosenCounts)
        p = p.withMeasure(Measure.MINUTES).withTarget(Target.Finite(30))
        assertEquals(mapOf("aumNamahShivaya.rounds" to 0, "aumNamahShivaya.minutes" to 30), p.chosenCounts)
    }

    @Test
    fun choicesIncludeTheTargetAndTheLoop() {
        assertEquals(listOf(Target.Finite(11), Target.Finite(54), Target.Finite(108), Target.Finite(216), Target.Loop), plan().choices)
        val p = plan(chosen = mapOf("aumNamahShivaya.rounds" to 21))
        assertEquals(
            "a target taken off the list stays offered",
            listOf(11, 21, 54, 108, 216).map(Target::Finite) + Target.Loop, p.choices,
        )
        assertEquals("without being saved back", listOf(11, 54, 108, 216), p.lists[Measure.ROUNDS])
        assertEquals("108", Target.Finite(108).text)
        assertEquals("∞", Target.Loop.text)
    }

    @Test
    fun addChoice() {
        var p = plan().addChoice(27)
        assertEquals(listOf(11, 27, 54, 108, 216), p.lists[Measure.ROUNDS])
        assertEquals(Target.Finite(27), p.target)
        p = p.addChoice(108)
        assertEquals("once", listOf(11, 27, 54, 108, 216), p.lists[Measure.ROUNDS])
        p = p.addChoice(10_000)
        assertEquals("out of range: nothing", Target.Finite(108), p.target)
        assertEquals("the other measure's list is untouched", listOf(5, 15, 30), p.lists[Measure.MINUTES])
    }

    @Test
    fun changeChoice() {
        var p = plan().changeChoice(54, to = 1008)
        assertEquals(listOf(11, 108, 216, 1008), p.lists[Measure.ROUNDS])
        assertEquals(Target.Finite(1008), p.target)
        p = p.changeChoice(1008, to = 11)
        assertEquals("into one already offered", listOf(11, 108, 216), p.lists[Measure.ROUNDS])
        p = p.changeChoice(11, to = 0)
        assertEquals("out of range: nothing", listOf(11, 108, 216), p.lists[Measure.ROUNDS])
    }

    @Test
    fun removeChoice() {
        var p = plan(chosen = mapOf("aumNamahShivaya.rounds" to 108))
        assertTrue(p.canRemoveChoice)
        p = p.removeChoice()
        assertEquals(listOf(11, 54, 216), p.lists[Measure.ROUNDS])
        assertEquals("the next larger", Target.Finite(216), p.target)
        p = p.removeChoice()
        assertEquals("else the next smaller", Target.Finite(54), p.target)
        p = p.withTarget(Target.Loop)
        assertFalse("the loop stays", p.canRemoveChoice)
        val last = plan(rounds = listOf(108))
        assertFalse("the last count stays", last.canRemoveChoice)
        assertEquals(listOf(108), last.removeChoice().lists[Measure.ROUNDS])
    }

    @Test
    fun measures() {
        assertEquals(4, Measure.ROUNDS.places)
        assertEquals(3, Measure.MINUTES.places)
        assertEquals(1..9_999, Measure.ROUNDS.range)
        assertEquals(1..999, Measure.MINUTES.range)
        assertNull(Target.Loop.count)
    }

    @Test
    fun limit() {
        val rounds = requireNotNull(plan().limit(Target.Finite(9), aum))
        assertEquals(9, rounds.count)
        assertTrue(rounds.endTime == aum.duration(count = 9) && rounds.fadeAt == aum.fadeStart(9))
        val minutes = requireNotNull(plan(measure = Measure.MINUTES).limit(Target.Finite(15), aum))
        assertEquals(aum.count(forSeconds = 900.0), minutes.count)
        assertTrue(minutes.endTime <= 900)
        assertNull(plan().limit(Target.Loop, aum))
        assertNull(plan().limit(Target.Finite(0), aum))
        assertNull(plan(measure = Measure.MINUTES).limit(Target.Finite(1000), aum))
    }
}
