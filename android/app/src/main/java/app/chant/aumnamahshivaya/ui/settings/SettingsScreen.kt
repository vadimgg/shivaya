package app.chant.aumnamahshivaya.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.reminders.ChantReminder
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences.AfterChant
import app.chant.aumnamahshivaya.session.ChantPreferences.LengthOptions
import app.chant.aumnamahshivaya.session.ChantPreferences.Visuals
import app.chant.aumnamahshivaya.theme.DesignSize
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.ReadingSize
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.ChantIcon
import app.chant.aumnamahshivaya.ui.components.ClosingOverlay
import app.chant.aumnamahshivaya.ui.components.Feedback
import app.chant.aumnamahshivaya.ui.components.Glow
import app.chant.aumnamahshivaya.ui.components.MIN_TAP
import app.chant.aumnamahshivaya.ui.components.ScreenTitle
import app.chant.aumnamahshivaya.ui.components.SensoryFeedback
import app.chant.aumnamahshivaya.ui.components.roundGlowFallback
import app.chant.aumnamahshivaya.ui.components.shadowBlur
import kotlinx.coroutines.delay

private typealias Style = Tokens.Typography.Settings
private typealias Emphasis = Tokens.Emphasis.Settings
private typealias Metrics = Tokens.Layout.Settings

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
private enum class Line { NAME, SESSION, LENGTH, VISUALS, TIMER, REMINDER, DAILY, REMINDER_MORE }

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
private enum class Taps { TAKEN, PASSED }

/** The reminder's time editor: closed, or open beneath its row. */
private enum class TimeEditor { CLOSED, OPEN }

/** The menus of choices: Settings opens one at a time (iOS: SettingsView.Menu). */
private enum class Menu { LENGTH, VISUALS }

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

/** A section: its name in the accent's capitals, a heading, then its rows, in the system's font size. */
@Composable
private fun Group(title: String, order: Line, way: SettingsMotion.Way, content: @Composable ColumnScope.() -> Unit) {
    // in the system's font size, as the rest of the app's lettering isn't (DesignScale)
    ReadingSize {
        Column {
            InkText(
                title, Tokens.Typography.label, LocalInk.current.accent(Tokens.Emphasis.Accent.normal),
                Modifier
                    .padding(bottom = Metrics.sectionBottom.dp)
                    .settingsLine(way, order.ordinal)
                    .semantics { heading() },
            )
            content()
        }
    }
}

/**
 * A row: at least the row's height, a hairline rule beneath, and within it its label: its pieces in a line `spacing`
 * apart, at least a tap's height (iOS: `row` and `settingLabel`; a label's 8, a switch's 12). The whole row takes the
 * tap. `onLabelBounds` hears where the label stands (window px), for a menu's choices to open over it.
 */
@Composable
private fun SettingRow(
    modifier: Modifier,
    spacing: Dp = 8.dp,
    onLabelBounds: (IntRect) -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val rule = LocalInk.current.accent(Emphasis.rule)
    Box(
        modifier
            .fillMaxWidth()
            .drawBehind {
                val thickness = 0.5.dp.toPx()
                drawRect(rule, Offset(0f, size.height - thickness), Size(size.width, thickness))
            }
            .padding(vertical = Metrics.rowVertical.dp)
            .heightIn(min = Metrics.rowMinHeight.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = MIN_TAP)
                .onGloballyPositioned { onLabelBounds(it.boundsInWindow().roundToIntRect()) },
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The least room between a row's name and its value or switch, beside the row's spacing (iOS: Spacer(minLength: 8)). */
@Composable
private fun RowScope.Gap() {
    Spacer(Modifier.width(8.dp))
}

/** A row's name, and beneath it, when it needs one, a line saying what it does. */
@Composable
private fun Titled(title: String, caption: String?, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Metrics.captionSpacing.dp)) {
        InkText(title, Style.rowTitle, ink.light, align = TextAlign.Start)
        if (caption != null) Caption(caption)
    }
}

/** A quiet line saying what a row does, or why it can't. */
@Composable
private fun Caption(text: String) {
    InkText(
        text, Tokens.Typography.caption, LocalInk.current.light.copy(alpha = Tokens.Emphasis.Text.quiet.toFloat()),
        align = TextAlign.Start,
    )
}

/** A row's value at its right, in the accent, with the chevrons saying a tap changes it. */
@Composable
private fun SettingValue(value: String) {
    val ink = LocalInk.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InkText(value, Tokens.Typography.soft, ink.accent, align = TextAlign.End)
        ChantIcon(
            ChantIcon.Symbol.UNFOLD_MORE, with(LocalDensity.current) { 15.sp.toDp() },
            ink.accent(Tokens.Emphasis.Accent.secondary),
        )
    }
}

/**
 * A row that opens its menu of choices (`field`), its current one in the accent at the right; the choices open in a
 * ChoicesPanel beside its value while `menu` is this one (iOS: SettingsView.settingMenu).
 */
@Composable
private fun <T> MenuRow(
    title: String,
    field: Menu,
    menu: Menu?,
    setMenu: (Menu?) -> Unit,
    choices: List<T>,
    current: T,
    name: (T) -> String,
    taps: Taps,
    area: IntRect,
    modifier: Modifier,
    caption: String? = null,
    choose: (T) -> Unit,
) {
    var label by remember { mutableStateOf(IntRect.Zero) }
    val value = name(current)
    // as its choices close (a choice, Back, a tap outside), TalkBack's focus comes back to the row (iOS: dismissMenu),
    // once the panel's window has gone
    val rowFocus = remember { FocusRequester() }
    var shownMenu by remember { mutableStateOf(menu) }
    LaunchedEffect(menu) {
        if (shownMenu == field && menu == null && taps == Taps.TAKEN) {
            withFrameNanos {}
            rowFocus.requestFocus()
        }
        shownMenu = menu
    }
    SettingRow(
        modifier
            .focusRequester(rowFocus)
            .then(if (taps == Taps.TAKEN) Modifier.clickable(role = Role.DropdownList) { setMenu(field) } else Modifier)
            .clearAndSetSemantics {
                contentDescription = title
                stateDescription = value
                role = Role.DropdownList
                onClick { setMenu(field); true }
            },
        onLabelBounds = { label = it },
    ) {
        Titled(title, caption, Modifier.weight(1f))
        Gap()
        SettingValue(value)
        if (menu == field) {
            ChoicesPanel(title, choices, selection = current, name, ChoicePlacement(label, area), close = { setMenu(null) }) {
                setMenu(null)
                choose(it)
            }
        }
    }
}

/** A row with a switch drawn in the ink (InkSwitch). The whole row toggles it; TalkBack reads it as a switch. */
@Composable
private fun SwitchRow(
    title: String,
    on: Boolean,
    taps: Taps,
    modifier: Modifier,
    caption: String? = null,
    enabled: Boolean = true,
    toggle: (Boolean) -> Unit,
) {
    SettingRow(
        modifier.then(
            if (taps == Taps.TAKEN) Modifier.toggleable(on, enabled, Role.Switch, onValueChange = toggle) else Modifier,
        ),
        spacing = 12.dp,
    ) {
        Titled(title, caption, Modifier.weight(1f))
        Gap()
        InkSwitch(on, enabled)
    }
}

/**
 * A switch drawn in the chant's ink: a hairline track, its knob dim at rest and lit when on, in place of the system's
 * bright white knob, which outshone everything else on the dark. Its size is iOS's (in code there too).
 */
@Composable
private fun InkSwitch(on: Boolean, enabled: Boolean = true) {
    val ink = LocalInk.current
    val lit by animateFloatAsState(if (on) 1f else 0f, SettingsMotion.toggle, label = "switch")
    val width = 48.dp
    val height = 28.dp
    val knob = 20.dp
    val inset = 4.dp
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer { alpha = if (enabled) 1f else Emphasis.switchDisabled.toFloat() }
            .drawBehind {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(ink.accent(Emphasis.switchOnFill * lit), cornerRadius = radius)
                val stroke = 0.8.dp.toPx()
                drawRoundRect(
                    lerp(ink.accent(Emphasis.switchOffStroke), ink.accent(Emphasis.switchOnStroke), lit),
                    Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke),
                    CornerRadius((size.height - stroke) / 2), style = Stroke(stroke),
                )
            },
    ) {
        val place = Modifier.offset { IntOffset((inset + (width - knob - inset * 2) * lit).roundToPx(), inset.roundToPx()) }
        // the knob's glow when on (iOS: a shadow of 6 pt in the accent): the knob blurred beneath it (Android 12 and
        // later), or before, a radial gradient as far
        val glow = ink.accent(Emphasis.switchKnobGlow * lit)
        if (Glow.drawn == Glow.BLURRED) Box(place.size(knob).shadowBlur(6.0).background(glow, CircleShape))
        Box(
            place
                .size(knob)
                .roundGlowFallback(glow, 6.0)
                .background(ink.accent(Emphasis.switchOffKnob), CircleShape)
                .graphicsLayer { alpha = lit }
                .background(ink.lightToAccent, CircleShape),
        )
    }
}
