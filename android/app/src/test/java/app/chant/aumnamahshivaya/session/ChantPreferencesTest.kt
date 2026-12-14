package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.testing.MemoryPreferences
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantPreferences.AfterChant
import app.chant.aumnamahshivaya.session.ChantPreferences.LengthOptions
import app.chant.aumnamahshivaya.session.ChantPreferences.Visuals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The preferences are read from the keys earlier versions wrote, so a listener's settings survive updates (as iOS's). */
class ChantPreferencesTest {
    private fun read(vararg values: Pair<String, Any>) = ChantPreferences(MemoryPreferences(mapOf(*values)))

    @Test
    fun freshInstall() {
        val p = read()
        assertEquals(Chant.AUM_NAMAH_SHIVAYA, p.chant)
        assertEquals(SessionPlan.Measure.ROUNDS, p.pickedMeasure)
        assertEquals(LengthOptions.ROUNDS_OR_MINUTES, p.lengthOptions)
        assertEquals(Visuals.First(3), p.visuals)
        assertEquals(AfterChant.SHANTI, p.afterChant)
        assertTrue(p.chosenCounts.isEmpty())
        assertEquals(listOf(11, 21, 27, 54, 108, 216, 1008), p.choices[SessionPlan.Measure.ROUNDS])
        assertEquals(listOf(5, 10, 15, 20, 30, 45, 60, 90, 120), p.choices[SessionPlan.Measure.MINUTES])
        assertNull(p.result)
    }

    @Test
    fun savedCountLists() {
        assertEquals(
            "in order, each once, > 0",
            listOf(11, 108), read("roundChoices" to "108,0,11,108,-3").choices[SessionPlan.Measure.ROUNDS],
        )
        assertEquals(
            "none left",
            ChantPreferences.defaultChoices[SessionPlan.Measure.MINUTES],
            read("minuteChoices" to "0").choices[SessionPlan.Measure.MINUTES],
        )
    }

    @Test
    fun oldVisualsKeys() {
        assertEquals(Visuals.Throughout, read("chantAnimation" to "throughout").visuals)
        assertEquals(Visuals.Off, read("chantAnimation" to "off").visuals)
        assertEquals(Visuals.First(9), read("chantAnimation" to "firstFew", "animatedRepetitions" to 9).visuals)
        assertEquals(Visuals.First(1), read("chantAnimation" to "firstFew", "animatedRepetitions" to 0).visuals)
    }

    @Test
    fun formerAutoStillnessSwitch() {
        assertEquals(Visuals.Throughout, read("autoStillness" to false).visuals)
        assertEquals(Visuals.First(3), read("autoStillness" to true).visuals)
    }

    @Test
    fun otherOldKeys() {
        assertEquals(LengthOptions.ROUNDS, read("durationOptions" to "count").lengthOptions)
        assertEquals(LengthOptions.MINUTES, read("durationOptions" to "minutes").lengthOptions)
        assertEquals(LengthOptions.ROUNDS_OR_MINUTES, read("durationOptions" to "nonsense").lengthOptions)
        assertEquals(AfterChant.MEDITATION_TIMER, read("showsPostChantTimer" to true).afterChant)
        assertEquals(SessionPlan.Measure.MINUTES, read("mode" to "MINUTES").pickedMeasure)
        assertEquals(SessionPlan.Measure.ROUNDS, read("mode" to "COUNT").pickedMeasure)
        assertEquals(
            "Android's saved counts, keyed as iOS keys them",
            mapOf("aumNamahShivaya.rounds" to 54, "shivaShiva.minutes" to 0),
            read("AUM_NAMAH_SHIVAYA.COUNT" to 54, "SHIVA_SHIVA.MINUTES" to 0).chosenCounts,
        )
    }

    @Test
    fun formerAutoStillnessSwitchIsRewrittenAsTheVisualsMode() {
        for ((switch, mode) in listOf(false to "throughout", true to "firstFew")) {
            val store = MemoryPreferences(mapOf("autoStillness" to switch, "animatedRepetitions" to 9))
            val first = ChantPreferences(store)
            assertEquals(mode, store.values["chantAnimation"])
            assertTrue("the switch goes", "autoStillness" !in store.values)
            assertEquals("read the same before and after", first.visuals, ChantPreferences(store).visuals)
        }
        assertEquals(Visuals.First(9), read("autoStillness" to true, "animatedRepetitions" to 9).visuals)
        val saved = MemoryPreferences(mapOf("autoStillness" to false, "chantAnimation" to "off"))
        assertEquals("a saved mode wins, as before", Visuals.Off, ChantPreferences(saved).visuals)
        assertEquals("off", saved.values["chantAnimation"])
        assertTrue("autoStillness" !in saved.values)
        val unknown = MemoryPreferences(mapOf("autoStillness" to false, "chantAnimation" to "nonsense"))
        assertEquals("an unknown mode left it to the switch", Visuals.Throughout, ChantPreferences(unknown).visuals)
        assertEquals(Visuals.Throughout, ChantPreferences(unknown).visuals)
    }

    @Test
    fun earlierCountKeysAreRewrittenAsIOSKeys() {
        val store = MemoryPreferences(
            mapOf("AUM_NAMAH_SHIVAYA.COUNT" to 54, "SHIVA_SHIVA.MINUTES" to 0, "mode" to "COUNT"),
        )
        val expected = mapOf("aumNamahShivaya.rounds" to 54, "shivaShiva.minutes" to 0)
        assertEquals(expected, ChantPreferences(store).chosenCounts)
        assertEquals(expected + ("mode" to "COUNT"), store.values)
        assertEquals("read the same again", expected, ChantPreferences(store).chosenCounts)
        val both = MemoryPreferences(mapOf("AUM_NAMAH_SHIVAYA.COUNT" to 54, "aumNamahShivaya.rounds" to 108))
        assertEquals("the current key wins", mapOf("aumNamahShivaya.rounds" to 108), ChantPreferences(both).chosenCounts)
        assertTrue("AUM_NAMAH_SHIVAYA.COUNT" !in both.values)
    }

    @Test
    fun aResultWithoutItsFinishIsReadAsFinishingAtEachLaunch() {
        val store = MemoryPreferences(
            mapOf("result.chant" to "AUM_NAMAH_SHIVAYA", "result.count" to 108, "result.elapsed" to 60_000L),
        )
        assertEquals(1_000L, ChantPreferences(store, now = { 1_000L }).result?.finishedAt)
        assertTrue("not rewritten", "result.finishedAt" !in store.values)
        assertEquals("the next launch's own", 2_000L, ChantPreferences(store, now = { 2_000L }).result?.finishedAt)
    }

    @Test
    fun aCurrentStoreIsLeftAsItIs() {
        val values = mapOf(
            "chantAnimation" to "firstFew", "animatedRepetitions" to 5, "aumNamahShivaya.rounds" to 108,
            "result.chant" to "SHIVA_SHIVA", "result.count" to 2, "result.elapsed" to 45_000L,
            "result.finishedAt" to 1_800_000_000_000L,
        )
        val store = MemoryPreferences(values)
        ChantPreferences(store)
        assertEquals(values, store.values)
    }

    @Test
    fun resultInMilliseconds() {
        val store = MemoryPreferences(
            mapOf("result.chant" to "SHIVA_SHIVA", "result.count" to 108, "result.elapsed" to 1_234_567L),
        )
        val saved = ChantPreferences(store, now = { 1_700_000_000_000L })
        assertEquals(
            "kept before its finish was: finished as it is read",
            ChantSession.Result(Chant.SHIVA_SHIVA, 108, 1_234.567, 1_700_000_000_000L), saved.result,
        )
        assertNull("no rounds", read("result.chant" to "SHIVA_SHIVA", "result.count" to 0, "result.elapsed" to 5L).result)
    }

    @Test
    fun roundTrip() {
        val store = MemoryPreferences(mapOf("autoStillness" to true))
        val p = ChantPreferences(store)
        p.chant = Chant.SHIVA_SHIVA
        p.pickedMeasure = SessionPlan.Measure.MINUTES
        p.lengthOptions = LengthOptions.MINUTES
        p.visuals = Visuals.First(27)
        p.afterChant = AfterChant.MEDITATION_TIMER
        p.chosenCounts = mapOf("shivaShiva.minutes" to 20)
        p.choices = p.choices + (SessionPlan.Measure.ROUNDS to listOf(11, 108))
        p.result = ChantSession.Result(Chant.SHIVA_SHIVA, 2, 45.0, 1_800_000_000_000L)
        val q = ChantPreferences(store)
        assertEquals("every launch opens on Aum", Chant.AUM_NAMAH_SHIVAYA, q.chant)
        assertTrue("the chant isn't saved", "chant" !in store.values)
        assertEquals(SessionPlan.Measure.MINUTES, q.pickedMeasure)
        assertEquals(LengthOptions.MINUTES, q.lengthOptions)
        assertEquals(Visuals.First(27), q.visuals)
        assertEquals(AfterChant.MEDITATION_TIMER, q.afterChant)
        assertEquals(mapOf("shivaShiva.minutes" to 20), q.chosenCounts)
        assertEquals(listOf(11, 108), q.choices[SessionPlan.Measure.ROUNDS])
        assertTrue("an unchanged list isn't saved", "minuteChoices" !in store.values)
        assertEquals(ChantSession.Result(Chant.SHIVA_SHIVA, 2, 45.0, 1_800_000_000_000L), q.result)
        assertEquals("saved under iOS's keys", 20, store.values["shivaShiva.minutes"])
        assertTrue("not under the earlier ones", "SHIVA_SHIVA.MINUTES" !in store.values)
        assertEquals(45_000L, store.values["result.elapsed"])
        assertEquals("durationOptions as iOS saves it", "minutes", store.values["durationOptions"])
        assertTrue("the earlier switch is gone", "autoStillness" !in store.values)
        p.result = null
        assertNull(ChantPreferences(store).result)
    }
}
