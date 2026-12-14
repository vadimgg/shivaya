package app.chant.aumnamahshivaya.ui.session

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.session.ChantControls
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** The session screen's controls after a tap: shown for a while, kept while paused. On the test's own clock. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionControlsStateTest {
    /** A session asked nothing: these tests don't tap the screen itself. */
    private val unused = Proxy.newProxyInstance(
        ChantControls::class.java.classLoader, arrayOf(ChantControls::class.java),
    ) { _, method, _ -> error("${method.name} not asked of the controls") } as ChantControls

    private val playback = mutableStateOf(Playback.PLAYING)

    /** The controls shown 3 s after a touch, on the test's clock, hiding when due for as long as the test runs. */
    private fun TestScope.following(): SessionControlsState {
        val controls = SessionControlsState(unused, playback, shownFor = 3_000) { testScheduler.currentTime * 1_000_000 }
        backgroundScope.launch { controls.hideWhenDue() }
        runCurrent()
        return controls
    }

    /** Hands the state's changes to whoever follows them, as a frame would, then lets `millis` pass. */
    private fun TestScope.settle(millis: Long) {
        Snapshot.sendApplyNotifications()
        runCurrent()
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun aToggleShowsAndHides() {
        val controls = SessionControlsState(unused, playback, shownFor = 3_000)
        assertFalse(controls.isShown)
        controls.toggle()
        assertTrue(controls.isShown)
        controls.toggle()
        assertFalse(controls.isShown)
        controls.show()
        controls.hide()
        assertFalse(controls.isShown)
    }

    @Test
    fun theyGoOnceTheirTimeIsUpUnlessPaused() = runTest {
        val controls = following()
        controls.show()
        settle(2_999)
        assertTrue("not yet", controls.isShown)
        settle(1)
        assertFalse(controls.isShown)

        playback.value = Playback.PAUSED
        controls.show()
        settle(10_000)
        assertTrue("kept while paused", controls.isShown)
    }

    @Test
    fun aTouchSetsANewTime() = runTest {
        val controls = following()
        controls.show()
        settle(2_000)
        controls.show()
        settle(2_999)
        assertTrue("shown 3 s from the second touch", controls.isShown)
        settle(1)
        assertFalse(controls.isShown)
    }

    @Test
    fun debugShowsThemForGood() = runTest {
        val controls = following()
        controls.showForGood()
        settle(60_000)
        assertTrue(controls.isShown)
    }
}
