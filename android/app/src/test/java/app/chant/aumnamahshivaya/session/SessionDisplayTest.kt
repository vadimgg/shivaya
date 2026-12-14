package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.testing.Shared
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantPreferences.Visuals
import app.chant.aumnamahshivaya.session.SessionDisplay.Mode
import app.chant.aumnamahshivaya.session.SessionDisplay.Notice
import app.chant.aumnamahshivaya.session.SessionDisplay.Picture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** As iOS's SessionDisplayTests, against the same shared files. */
class SessionDisplayTest {
    private val aum = Shared.timeline("chant-loop")
    private val shiva = Shared.timeline("shiva-loop")

    private fun display(
        visuals: Visuals,
        chant: Chant = Chant.AUM_NAMAH_SHIVAYA,
        count: Int? = null,
    ): SessionDisplay {
        val timeline = if (chant == Chant.AUM_NAMAH_SHIVAYA) aum else shiva
        val limit = count?.let { SessionPlan.Limit(it, timeline.duration(count = it), timeline.fadeStart(it)) }
        return SessionDisplay(ChantSession.Run(1, chant, timeline, limit, visuals), Shared.aum.timings)
    }

    /** When Aum's recitation `i` has folded back into darkness (iOS: KindleLight.folded). */
    private fun folded(i: Int): Double {
        val c = requireNotNull(aum.cycle(index = i))
        return minOf(c.voiceEnd + 5.8, requireNotNull(aum.cycle(index = i + 1)).aum - 2.1)
    }

    @Test
    fun visualsOff() {
        val s = display(Visuals.Off).sample(30.0)
        assertTrue(s.mode == Mode.STILLNESS && s.stillness == 1.0 && s.dim == 0.0)
        assertEquals(Picture.OPENING, s.picture)
        assertNull(s.notice)
    }

    @Test
    fun dimmingWithVisualsOffChangesImmediately() {
        val display = display(Visuals.Off)
        display.choose(Mode.DIMMED, 10.0)
        assertEquals(1.0, display.sample(10.0).dim, 0.0)
        assertEquals(1.0, display.sample(10.0).stillness, 0.0)
        display.choose(Mode.STILLNESS, 15.0)
        assertEquals(0.0, display.sample(15.0).dim, 0.0)
    }

    @Test
    fun askingForVisualsWhenOff() {
        val d = display(Visuals.Off)
        d.choose(Mode.VISUALS, 10.0)
        assertEquals(Mode.VISUALS, d.chosen)
        assertEquals(1.0, d.sample(10.0).stillness, 0.0)
        assertEquals(0.0, d.sample(10 + SessionDisplay.stillnessFade).stillness, 0.0)
        assertEquals(Picture.CHANT, d.sample(11.0).picture)
        d.choose(Mode.STILLNESS, 20.0)
        assertEquals("the picture keeps following the chant", Picture.CHANT, d.sample(30.0).picture)
    }

    /** Android's screen reads the artwork's time from the sample: the opening holds at 0. */
    @Test
    fun visualsOffKeepTheOpeningImageUntilTheListenerAsksForThem() {
        val display = display(Visuals.Off, Chant.SHIVA_SHIVA)
        assertEquals(Picture.OPENING, display.sample(5.0).picture)
        display.choose(Mode.VISUALS, 5.0)
        display.choose(Mode.STILLNESS, 10.0)
        val settled = display.sample(20.0)
        assertEquals(1.0, settled.stillness, 1e-8)
    }

    @Test
    fun throughout() {
        val s = display(Visuals.Throughout).sample(500.0)
        assertTrue(s.mode == Mode.VISUALS && s.stillness == 0.0 && s.notice == null && s.picture == Picture.CHANT)
    }

    @Test
    fun aumSettlesAfterItsRounds() {
        val d = display(Visuals.First(3))
        val noticeAt = aum.end(of = 2)
        val settleAt = folded(2)
        assertNull(d.sample(noticeAt - 0.01).notice)
        assertEquals(Notice.SETTLING, d.sample(noticeAt).notice)
        assertEquals(Mode.VISUALS, d.sample(settleAt - 1.01).mode)
        assertEquals(Mode.STILLNESS, d.sample(settleAt - 1).mode)
        assertEquals(1.0, d.sample(settleAt + 1.5).stillness, 0.0)
        assertNull(d.sample(settleAt + 1.5).notice)
    }

    @Test
    fun shivaSettlesAfterItsRounds() {
        val d = display(Visuals.First(1), Chant.SHIVA_SHIVA)
        val end = shiva.end(of = 0)
        assertNull(d.sample(end - 4.01).notice)
        assertEquals(Notice.SETTLING, d.sample(end - 4).notice)
        assertEquals(1.0, d.sample(end + 2.5).stillness, 0.0)
    }

    @Test
    fun noSettlingWhenTheSessionEndsFirst() {
        val d = display(Visuals.First(9), count = 9)
        assertEquals(0.0, d.sample(aum.duration(count = 9)).stillness, 0.0)
        assertNull(d.sample(aum.duration(count = 9)).notice)
    }

    @Test
    fun dimmingEasesFromWhereItStood() {
        val d = display(Visuals.Throughout)
        d.choose(Mode.DIMMED, 40.0)
        assertEquals(0.0, d.sample(40.0).dim, 0.0)
        val halfway = d.sample(40 + SessionDisplay.dimFade / 2).dim
        assertTrue(halfway > 0.4 && halfway < 0.6)
        assertEquals(1.0, d.sample(40 + SessionDisplay.dimFade).dim, 0.0)
        assertEquals(1.0, d.sample(40 + SessionDisplay.stillnessFade).stillness, 0.0)
        d.choose(Mode.VISUALS, 50.0)
        assertEquals(1.0, d.sample(50.0).dim, 0.0)
        assertEquals(0.0, d.sample(50 + SessionDisplay.stillnessFade).stillness, 0.0)
        assertEquals(0.0, d.sample(50 + SessionDisplay.dimFade).dim, 0.0)
    }

    @Test
    fun fadesAreTheTheme() {
        assertEquals(2.5, SessionDisplay.stillnessFade, 0.0)
        assertEquals(1.5, SessionDisplay.dimFade, 0.0)
    }
}
