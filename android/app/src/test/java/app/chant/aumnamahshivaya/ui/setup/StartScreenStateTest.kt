package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.runtime.mutableStateOf
import app.chant.aumnamahshivaya.Shared
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.SettingsOverlay
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import app.chant.aumnamahshivaya.ui.setup.counts.CountDraft
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** What the start screen's taps do with Settings and the count panel over it (StartScreenState). */
class StartScreenStateTest {
    private val scope = CoroutineScope(Job())

    @After
    fun tearDown() = scope.cancel()

    /** A session on Shiva's start screen, asked nothing but where it stands. */
    private val phase = MutableStateFlow<ChantSession.Phase>(
        ChantSession.Phase.Setup(
            SessionPlan(
                Chant.SHIVA_SHIVA, SessionPlan.Measure.ROUNDS, ChantPreferences.LengthOptions.ROUNDS_OR_MINUTES,
                emptyMap(), mapOf(SessionPlan.Measure.ROUNDS to listOf(108)),
            ),
            ChantSession.Readiness.Loading, ChantPreferences.Visuals.Throughout, ChantPreferences.AfterChant.SHANTI,
        ),
    )
    private val controls = Proxy.newProxyInstance(
        ChantControls::class.java.classLoader, arrayOf(ChantControls::class.java),
    ) { _, method, _ ->
        if (method.name == "getPhase") phase else error("${method.name} not asked of the start screen")
    } as ChantControls

    private val change = ChantSwitch(controls, Shared.aum.timings, scope, snow = { null })
    private val screen = StartScreenState(
        change, StartScreenLight(change, Shared.aum.timings, Shared.kailash),
        mutableStateOf(SettingsOverlay.HIDDEN), mutableStateOf<CountPanel>(CountPanel.Closed), Chant.AUM_NAMAH_SHIVAYA,
    )

    @Test
    fun theCountPanelOpensAndStepsBackThroughTheFooter() {
        assertFalse(screen.linesAway)
        assertFalse(screen.panelMounted)
        screen.openCountPanel()
        assertEquals(CountPanel.Open, screen.countPanel)
        assertTrue(screen.linesAway)
        assertEquals(SettingsMotion.Way.GOING, screen.away)
        assertEquals("the count stays: the panel takes it over", SettingsMotion.Way.COMING, screen.countAway)

        screen.countPanel = CountPanel.Setting(CountDraft(108, 4, CountDraft.Purpose.Adding))
        screen.footerLink()
        assertEquals("from the dials, back to the list", CountPanel.Open, screen.countPanel)
        screen.footerLink()
        assertEquals(CountPanel.Closing, screen.countPanel)
        assertFalse(screen.linesAway)
        assertTrue("mounted until it has gone", screen.panelMounted)
    }

    @Test
    fun settingsTakeTheChantsTonesAndHoldTheOtherTaps() {
        assertEquals(Chant.AUM_NAMAH_SHIVAYA, screen.settingsChant)
        screen.footerLink()
        assertEquals(SettingsOverlay.SHOWN, screen.settings)
        assertEquals("the start screen's chant as Settings opens", Chant.SHIVA_SHIVA, screen.settingsChant)
        assertEquals(SettingsMotion.Way.GOING, screen.countAway)

        screen.openCountPanel()
        assertEquals(CountPanel.Closed, screen.countPanel)
        screen.changeChant()
        assertNull("no change while Settings shows", change.handoff)
    }
}
