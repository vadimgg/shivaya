package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.SettingsOverlay
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanel

/**
 * The start screen's own state (iOS: SetupView's `@State`s), and what its taps do: the change of chant (`change`) and
 * the light passing over its lines (`light`); Settings and the count panel over it, each kept through a recreation of
 * the screen; where its title's foot, its top and the chosen count stand. Compose state, each part read where it is
 * used: the places read as they are laid out or drawn compose nothing.
 */
@Stable
internal class StartScreenState(
    val change: ChantSwitch,
    val light: StartScreenLight,
    savedSettings: MutableState<SettingsOverlay>,
    savedCountPanel: MutableState<CountPanel>,
    chant: Chant,
) {
    /** Settings over the start screen: hidden, shown, or closing (its lines still leaving), mounted until they have gone. */
    var settings: SettingsOverlay by savedSettings

    /** The count panel over the start screen (CountPanel), mounted until it has closed; kept, as Settings is. */
    var countPanel: CountPanel by savedCountPanel

    /** The chant whose tones Settings takes: the start screen's as it last opened. */
    var settingsChant: Chant by mutableStateOf(chant)
        private set

    /** Debug: how far (dp) the count panel's reel is held into a swipe (StartScreenDebug); null unless asked. */
    var debugCountsSwipe: Double? by mutableStateOf(null)

    /** The Devanagari's foot on screen (px), for where the drops gather. */
    var titleBottom: Float? by mutableStateOf(null)

    /** The screen's top left in the root (px), read as the count panel and the drops' thread are placed. */
    var origin: Offset by mutableStateOf(Offset.Zero)

    /** Where the wheel's chosen count stands (in the root), for the count panel to take it over in place. */
    var chosenBounds: Rect by mutableStateOf(Rect.Zero)

    /** Where TalkBack's focus goes back to as Settings closes (iOS: footerFocused). */
    val footerFocus = FocusRequester()

    val showsSettings: Boolean get() = settings == SettingsOverlay.SHOWN

    /** The start screen's lines give way to Settings, or to the count panel. */
    val linesAway: Boolean get() = showsSettings || countPanel.isShown

    /** Settings or the count panel is over the screen, or still leaving it. */
    val panelMounted: Boolean get() = settings != SettingsOverlay.HIDDEN || countPanel != CountPanel.Closed

    /**
     * How the start screen's lines move (SettingsMotion, each numbered from Begin, nearest the button): giving way to
     * Settings or the count panel, or coming back.
     */
    val away: SettingsMotion.Way get() = if (linesAway) SettingsMotion.Way.GOING else SettingsMotion.Way.COMING

    /**
     * How the count's own line moves: it gives way to Settings only, as the count panel takes its count over in place
     * and its words give way inside it.
     */
    val countAway: SettingsMotion.Way get() = if (showsSettings) SettingsMotion.Way.GOING else SettingsMotion.Way.COMING

    /**
     * Each line animates itself (SettingsMotion); the settings layer stays, closing, until it has gone again. Closing,
     * TalkBack's focus moves to the footer's link.
     */
    fun setSettingsVisible(visible: Boolean) {
        if (visible) settingsChant = change.chant
        settings = if (visible) SettingsOverlay.SHOWN else SettingsOverlay.CLOSING
        if (!visible) footerFocus.requestFocus()
    }

    /** A tap on the chosen count opens the count panel, unless Settings is open or the chant is changing. */
    fun openCountPanel() {
        if (countPanel == CountPanel.Closed && settings != SettingsOverlay.SHOWN && !change.isBusy) {
            countPanel = CountPanel.Open
        }
    }

    /** A tap on the name changes chant (ChantSwitch), unless Settings is open. */
    fun changeChant() {
        if (!showsSettings) change.tap()
    }

    /** The footer's link: Settings, or Back from Settings or the count panel (from its dials, back to its list). */
    fun footerLink() {
        if (countPanel.isShown) countPanel = countPanel.back() else setSettingsVisible(settings != SettingsOverlay.SHOWN)
    }
}

/**
 * The start screen's state for `change` and `light`, Settings and the count panel kept through a recreation of the
 * screen (rememberSaveable; the count panel by CountPanel.Saver), `chant` the one it opens on.
 */
@Composable
internal fun rememberStartScreenState(change: ChantSwitch, light: StartScreenLight, chant: Chant): StartScreenState {
    val settings = rememberSaveable { mutableStateOf(SettingsOverlay.HIDDEN) }
    val countPanel = rememberSaveable(stateSaver = CountPanel.Saver) { mutableStateOf<CountPanel>(CountPanel.Closed) }
    return remember(change, light) { StartScreenState(change, light, settings, countPanel, chant) }
}
