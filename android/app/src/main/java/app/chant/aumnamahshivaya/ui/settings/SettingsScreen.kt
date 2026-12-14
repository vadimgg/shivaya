package app.chant.aumnamahshivaya.ui.settings

import android.content.Intent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.reminders.ChantReminder
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences.AfterChant
import app.chant.aumnamahshivaya.session.ChantPreferences.LengthOptions
import app.chant.aumnamahshivaya.session.ChantPreferences.Visuals
import app.chant.aumnamahshivaya.theme.DesignSize
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.ClosingOverlay
import app.chant.aumnamahshivaya.ui.components.Feedback
import app.chant.aumnamahshivaya.ui.components.MIN_TAP
import app.chant.aumnamahshivaya.ui.components.ScreenTitle
import app.chant.aumnamahshivaya.ui.components.SensoryFeedback
import kotlinx.coroutines.delay

internal typealias Style = Tokens.Typography.Settings
internal typealias Emphasis = Tokens.Emphasis.Settings
internal typealias Metrics = Tokens.Layout.Settings

/**
 * The settings layer over the start screen: hidden, shown, or closing until its lines finish going (SettingsMotion.closed).
 */
internal enum class SettingsOverlay : ClosingOverlay<SettingsOverlay> {
    HIDDEN, SHOWN, CLOSING;

    /** Which way its lines are moving. */
    val way: SettingsMotion.Way get() = if (this == SHOWN) SettingsMotion.Way.COMING else SettingsMotion.Way.GOING

    override val isClosing: Boolean get() = this == CLOSING
    override val gone: SettingsOverlay get() = HIDDEN
    override val closingTime: Double get() = SettingsMotion.closed
}

/** How long the visuals play before the screen settles into stillness: the choices offered. */
private val visualRounds = listOf(1, 3, 9, 27)

/** The lines that come in one after another, top to bottom: the name, then the sections and their rows. */
internal enum class Line { NAME, SESSION, LENGTH, VISUALS, TIMER, REMINDER, DAILY, REMINDER_MORE }

/**
 * The settings layer (iOS: SettingsView) shares the start screen's title line, palette, and artwork. Its rows read as
 * plain sentences (Cormorant Medium); Cinzel's capitals are kept for the screen's name and the section names. Its
 * choices go to the session (`controls`), which saves them.
 */
@Composable
internal fun SettingsScreen(
    lengthOptions: LengthOptions,
    visuals: Visuals,
    afterChant: AfterChant,
    controls: ChantControls,
    reminder: ChantReminder,
    /** Its lines come and go one after another (SettingsMotion). */
    overlay: SettingsOverlay,
    titleTop: Dp,
    footerHeight: Dp,
) {
    // Where its lines are going: away until it appears, so they unfold; then following the overlay.
    var way by remember { mutableStateOf(SettingsMotion.Way.GOING) }
    LaunchedEffect(overlay) { way = overlay.way }
    // as it appears, TalkBack's focus moves to its name (iOS: titleFocused), once the name has gathered in its place;
    // asked at once, TalkBack would keep it on the footer's link as the layer comes in
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(overlay) {
        if (overlay != SettingsOverlay.SHOWN) return@LaunchedEffect
        delay((Tokens.Motion.Settings.nameComingDelay * 1_000).toLong())
        titleFocus.requestFocus()
    }
    val taps = if (overlay == SettingsOverlay.SHOWN) Taps.TAKEN else Taps.PASSED
    val scroll = rememberScrollState()
    LaunchedEffect(overlay) { if (overlay == SettingsOverlay.HIDDEN) scroll.scrollTo(0) }
    // a tick as the visuals change, as iOS's `.sensoryFeedback(.selection, trigger: preferences.visuals)`
    SensoryFeedback(visuals, Feedback.SELECTION)
    /** The menu whose choices are open, if one is (iOS: menu). */
    var menu by remember { mutableStateOf<Menu?>(null) }
    var timeEditor by remember { mutableStateOf(TimeEditor.CLOSED) }
    // a menu and the time's editor close with the overlay, and the editor when the reminder goes off
    val reminderOn = reminder.shown.minute != null
    LaunchedEffect(overlay, reminderOn) {
        if (overlay != SettingsOverlay.SHOWN) menu = null
        if (overlay != SettingsOverlay.SHOWN || !reminderOn) timeEditor = TimeEditor.CLOSED
    }

    // where a menu's choices may open: the layer above the footer (window px)
    var area by remember { mutableStateOf(IntRect.Zero) }
    Column(
        Modifier
            .fillMaxSize()
            // shown, it takes the taps over the start screen beneath; closing, it lets them through
            .then(if (taps == Taps.TAKEN) Modifier.pointerInput(Unit) {} else Modifier.clearAndSetSemantics {})
            .padding(bottom = footerHeight)
            .onGloballyPositioned { area = it.boundsInWindow().roundToIntRect() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ScreenTitle(
            "Settings",
            Modifier
                .padding(top = titleTop, bottom = Metrics.titleBottom.dp)
                .settingsLine(way, Line.NAME.ordinal, spread = 0.08f)
                .focusRequester(titleFocus)
                .focusable(enabled = taps == Taps.TAKEN),
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                // hidden, no scroll at all: a disabled one still takes the touches over the start screen beneath
                .then(
                    if (overlay == SettingsOverlay.HIDDEN) Modifier
                    else Modifier.verticalScroll(scroll, enabled = taps == Taps.TAKEN),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // padded, then capped, as iOS's `.frame(maxWidth: 420).padding(.horizontal, 30)`
            Column(
                Modifier
                    .padding(horizontal = 30.dp, vertical = 4.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Metrics.sectionSpacing.dp),
            ) {
                Group("Session", Line.SESSION, way) {
                    MenuRow(
                        "Length", Menu.LENGTH, menu, { menu = it },
                        LengthOptions.entries, lengthOptions, { it.title }, taps, area,
                        Modifier.settingsLine(way, Line.LENGTH.ordinal),
                        choose = controls::selectLengthOptions,
                    )
                    MenuRow(
                        "Visuals", Menu.VISUALS, menu, { menu = it },
                        visualsChoices(visuals), visuals, { it.title }, taps, area,
                        Modifier.settingsLine(way, Line.VISUALS.ordinal),
                        caption = visualsCaption(visuals),
                        choose = controls::selectVisuals,
                    )
                    SwitchRow(
                        "Meditation timer", afterChant == AfterChant.MEDITATION_TIMER, taps,
                        Modifier.settingsLine(way, Line.TIMER.ordinal),
                        caption = "Counts up after the chant ends.",
                        toggle = { controls.selectAfterChant(if (it) AfterChant.MEDITATION_TIMER else AfterChant.SHANTI) },
                    )
                }
                Group("Reminder", Line.REMINDER, way) {
                    SwitchRow(
                        "Daily reminder", reminder.shown.minute != null, taps,
                        Modifier.settingsLine(way, Line.DAILY.ordinal),
                        // iOS shows a failure in an alert; Android draws no system dialogs, so it shows here
                        caption = reminder.failure?.message,
                        enabled = reminder.shown != ChantReminder.Status.Blocked,
                        toggle = { if (it) reminder.turnOn() else reminder.turnOff() },
                    )
                    ReminderMore(
                        reminder, timeEditor, taps, Modifier.settingsLine(way, Line.REMINDER_MORE.ordinal),
                        toggleEditor = { timeEditor = if (timeEditor == TimeEditor.OPEN) TimeEditor.CLOSED else TimeEditor.OPEN },
                    )
                }
            }
        }
    }
}

/** Whether a layer takes taps, or lets them through to what lies beneath. */
internal enum class Taps { TAKEN, PASSED }

/** The reminder's time editor: closed, or open beneath its row. */
private enum class TimeEditor { CLOSED, OPEN }

/** The menus of choices: Settings opens one at a time (iOS: SettingsView.Menu). */
internal enum class Menu { LENGTH, VISUALS }

/** The choices offered, in the session's own words: throughout, for the first few rounds, or off. */
private fun visualsChoices(current: Visuals): List<Visuals> {
    // An earlier setting of another number stays on the list.
    val rounds = (visualRounds + listOfNotNull((current as? Visuals.First)?.rounds)).distinct().sorted()
    return listOf(Visuals.Throughout) + rounds.map { Visuals.First(it) } + Visuals.Off
}

private fun visualsCaption(visuals: Visuals): String? = when (visuals) {
    Visuals.Throughout -> null
    is Visuals.First -> "Then the screen settles into stillness."
    Visuals.Off -> "The picture stays still. Words change without animation."
}

/** In the session's own words: "Throughout", "For 3 rounds", "Off". */
private val Visuals.title: String
    get() = when (this) {
        Visuals.Throughout -> "Throughout"
        is Visuals.First -> "For $rounds ${Chant.roundUnit(rounds)}"
        Visuals.Off -> "Off"
    }

/**
 * Beneath the reminder: its time when it is on (a tap opens its editor), or the way to the system's settings when
 * notifications are off.
 */
@Composable
private fun ReminderMore(
    reminder: ChantReminder,
    timeEditor: TimeEditor,
    taps: Taps,
    modifier: Modifier,
    toggleEditor: () -> Unit,
) {
    val ink = LocalInk.current
    val context = LocalContext.current
    Column(modifier) {
        if (reminder.shown == ChantReminder.Status.Blocked) {
            Column(
                Modifier.padding(top = Metrics.reminderTop.dp),
                verticalArrangement = Arrangement.spacedBy(Metrics.captionSpacing.dp),
            ) {
                Caption("Notifications are off for this app.")
                Box(
                    Modifier
                        .heightIn(min = MIN_TAP)
                        .then(
                            if (taps == Taps.TAKEN) Modifier.clickable(role = Role.Button) {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                )
                            } else Modifier,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    InkText("Open notification settings", Style.link, ink.accent, align = TextAlign.Start)
                }
            }
        }
        val minute = reminder.shown.minute
        AnimatedVisibility(
            minute != null,
            enter = fadeIn(SettingsMotion.revealed()) + expandVertically(SettingsMotion.revealed()),
            exit = fadeOut(SettingsMotion.revealed()) + shrinkVertically(SettingsMotion.revealed()),
        ) {
            // the last time shown stays while it fades
            val last = remember { LastMinute(minute ?: 0) }
            if (minute != null) last.minute = minute
            val value = ReminderTimeEditor.display(last.minute)
            Column {
                SettingRow(
                    Modifier
                        .then(if (taps == Taps.TAKEN) Modifier.clickable(onClick = toggleEditor) else Modifier)
                        .clearAndSetSemantics {
                            contentDescription = "Time"
                            stateDescription = value
                            selected = timeEditor == TimeEditor.OPEN
                            onClick { toggleEditor(); true }
                        },
                ) {
                    Titled("Time", null, Modifier.weight(1f))
                    Gap()
                    SettingValue(value)
                }
                AnimatedVisibility(
                    timeEditor == TimeEditor.OPEN,
                    enter = fadeIn(SettingsMotion.revealed()) + expandVertically(SettingsMotion.revealed()),
                    exit = fadeOut(SettingsMotion.revealed()) + shrinkVertically(SettingsMotion.revealed()),
                ) {
                    // its reel is spaced for its numbers at the theme's size
                    DesignSize { ReminderTimeEditor(last.minute, reminder::remind) }
                }
            }
        }
    }
}

/**
 * The reminder's last time, kept while its row fades once the reminder is off: a plain holder, written as a time comes
 * and read only by the composition that writes it.
 */
private class LastMinute(var minute: Int)
