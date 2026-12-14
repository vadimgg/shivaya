package app.chant.aumnamahshivaya.ui.setup

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.focusable
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.debug.DebugLaunch
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.BakedBlizzard
import app.chant.aumnamahshivaya.graphics.BlizzardPlayback
import app.chant.aumnamahshivaya.graphics.BlizzardWeather
import app.chant.aumnamahshivaya.graphics.KailashTuning
import app.chant.aumnamahshivaya.graphics.KindlePlacement
import app.chant.aumnamahshivaya.graphics.KindleSky
import app.chant.aumnamahshivaya.graphics.MeditationSky
import app.chant.aumnamahshivaya.graphics.rememberStormAtlas
import app.chant.aumnamahshivaya.reminders.ChantReminder
import app.chant.aumnamahshivaya.reminders.ReminderCenter
import app.chant.aumnamahshivaya.reminders.ReminderStore
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.ChantPreferences.Visuals
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.theme.InkPalette
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.Feedback
import app.chant.aumnamahshivaya.ui.components.SensoryFeedback
import app.chant.aumnamahshivaya.ui.components.LettingGo
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.SettingsOverlay
import app.chant.aumnamahshivaya.ui.settings.SettingsScreen
import app.chant.aumnamahshivaya.ui.opening.Intro
import app.chant.aumnamahshivaya.ui.opening.IntroLine
import app.chant.aumnamahshivaya.ui.setup.change.ChantChange
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanel
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanelScreen
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import app.chant.aumnamahshivaya.ui.opening.introLine

internal typealias Metrics = Tokens.Layout.Setup

/**
 * The start screen (iOS: SetupView), for either chant: its name at the top, its picture, and beneath, always in the same
 * place, the plan's choices, why the last session stopped if it failed, Begin, and a link to Settings, which opens over
 * it. A tap on the chosen count opens the count panel over it, the count staying in place. The footer keeps clear of
 * the navigation bar's place even while the bar is hidden, as iOS's keeps clear of the home indicator.
 *
 * Aum Namah Shivaya's picture is the linga resting as a golden rim in the darkness, a drop of light now and then falling
 * from beneath the name. Shiva Shiva's is the user's painting, quietly alive (MeditationSky), the wind gusting at its
 * summit now and then (ShivaGusts).
 *
 * A tap on the name changes chant (ChantSwitch): from Aum, its drop falls and its impact opens Shiva's picture from the
 * crown; from Shiva, the snow crosses Kailash and the golden rim emerges beneath it. The name dissolves as the new one
 * gathers, the controls cross over as the wave reaches them, and the tones ease to the new chant's.
 *
 * As the app opens, the window's intro plays over it (`intro`, Intro): until it leaves, the screen's sky is unseen and
 * its lines away; then its lines come in one after another and its sky shows, its rim fully risen as the intro's
 * picture gives way to it. The work that would compete with the intro (Settings measured ahead, the other painting
 * prepared, the debug launch followed) waits for it to end.
 */
@Composable
internal fun SetupScreen(
    setup: ChantSession.Phase.Setup,
    controls: ChantControls,
    intro: Intro?,
    debugLaunch: DebugLaunch?,
    debugLaunchShown: () -> Unit,
    skyPlayback: Playback,
) {
    val chant = setup.plan.chant
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Aum's numbers: a bundled file, which must be there (as iOS's AumTuning.current; the service has read it already)
    val aum = remember { checkNotNull(AumTuning.current(context.assets)) { "aum.json missing, or malformed" } }
    /** The change of chant, and the screen's clocks and tones (ChantSwitch). */
    var viewport by remember { mutableStateOf(Size.Zero) }
    val change = remember {
        ChantSwitch(controls, aum.timings, scope, { BlizzardPlayback.create(context.applicationContext, viewport) })
    }
    DisposableEffect(change) {
        change.appeared()
        onDispose { change.disappeared() }
    }
    // the app opening onto this screen: its rim fully risen as the intro gives way to it, its first drop following
    // (read once the intro knows when; a start screen composed after the intro has gone lets its rim rise on its own)
    LaunchedEffect(change, intro) {
        val opened = intro?.let { snapshotFlow { it.openedAt }.filterNotNull().first() } ?: return@LaunchedEffect
        if (opened > frameSeconds()) change.openedAt(opened)
    }
    // Kailash's numbers, for where its gusts' light leaves from (as Aum's, bundled and already read by the service)
    val kailash = remember { checkNotNull(KailashTuning.current(context.assets)) { "kailash.json missing, or malformed" } }
    /** The light passing over the title and controls (StartScreenLight), followed for each of its schedules. */
    val light = remember { StartScreenLight(change, aum.timings, kailash) }
    LaunchedEffect(light.schedule) { light.follow() }

    /** Settings over the start screen: hidden, shown, or closing (its lines still leaving), mounted until they have gone. */
    var settings by rememberSaveable { mutableStateOf(SettingsOverlay.HIDDEN) }
    val showsSettings = settings == SettingsOverlay.SHOWN
    var settingsChant by remember { mutableStateOf(chant) }
    var settingsPrepared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Measure the hidden settings once the start screen has had a chance to settle.
        intro?.awaitDone()
        delay((Tokens.Motion.screenFade * 1_000).toLong())
        settingsPrepared = true
    }

    // where TalkBack's focus goes back to as Settings closes (iOS: footerFocused)
    val footerFocus = remember { FocusRequester() }

    /**
     * Each line animates itself (SettingsMotion); the settings layer stays, closing, until it has gone again. Closing,
     * TalkBack's focus moves to the footer's link.
     */
    fun setSettingsVisible(visible: Boolean) {
        if (visible) settingsChant = change.chant
        settings = if (visible) SettingsOverlay.SHOWN else SettingsOverlay.CLOSING
        if (!visible) footerFocus.requestFocus()
    }
    LettingGo(settings) { settings = it }

    /** The count panel over the start screen (CountPanel), mounted until it has closed; kept, as Settings is. */
    var countPanel by rememberSaveable(stateSaver = CountPanel.Saver) { mutableStateOf<CountPanel>(CountPanel.Closed) }
    /** Debug: how far (dp) the count panel's reel is held into a swipe (StartScreenDebug); null unless asked. */
    var debugCountsSwipe by remember { mutableStateOf<Double?>(null) }
    LettingGo(countPanel) { countPanel = it }

    /** The daily reminder, read again as the start screen shows and whenever the app comes back to the front. */
    val reminder = rememberChantReminder()
    LifecycleResumeEffect(reminder) {
        reminder.refresh()
        onPauseOrDispose {}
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

    /** The start screen's lines give way to Settings, or to the count panel. */
    val linesAway = showsSettings || countPanel.isShown

    /** The footer's link: Settings, or Back from Settings or the count panel (from its dials, back to its list). */
    fun footerLink() {
        if (countPanel.isShown) countPanel = countPanel.back() else setSettingsVisible(settings != SettingsOverlay.SHOWN)
    }
    BackHandler(enabled = linesAway, onBack = ::footerLink)
    PlanFeedback(setup.plan)
    ChantFeedback(chant)
    // Debug: the launch's `settings`, `counts…`, `settingsEvery` and `switchEvery` (StartScreenDebug)
    LaunchedEffect(debugLaunch) {
        val launch = debugLaunch?.takeIf { it.forStartScreen } ?: return@LaunchedEffect
        intro?.awaitDone()
        StartScreenDebug(
            setSettingsVisible = ::setSettingsVisible,
            showsSettings = { settings == SettingsOverlay.SHOWN },
            openCountPanel = ::openCountPanel,
            setCountPanel = { countPanel = it },
            holdCountsSwipe = { debugCountsSwipe = it },
            controls = controls,
            plan = { (controls.phase.value as? ChantSession.Phase.Setup)?.plan ?: setup.plan },
            changeChant = ::changeChant,
        ).followDebugLaunch(launch, debugLaunchShown)
    }
    // Prepare the other painting after the first screen has had a chance to draw.
    LaunchedEffect(change) {
        intro?.awaitDone()
        delay(1_000)
        if (controls.phase.value !is ChantSession.Phase.Setup) return@LaunchedEffect
        when (change.chant) {
            Chant.AUM_NAMAH_SHIVAYA -> MeditationSky.prepare(context)
            Chant.SHIVA_SHIVA -> KindleSky.prepare(context)
        }
    }
    // The tap also requests it, in case the change starts before that warmup.
    val from = change.handoff?.from
    LaunchedEffect(from) {
        when (from) {
            Chant.SHIVA_SHIVA -> KindleSky.prepare(context)
            Chant.AUM_NAMAH_SHIVAYA -> MeditationSky.prepare(context)
            null -> Unit
        }
    }
    var warmCrown by remember { mutableStateOf(false) }
    LaunchedEffect(chant, change.isActive) {
        warmCrown = false
        if (change.isActive) return@LaunchedEffect
        when (chant) {
            Chant.AUM_NAMAH_SHIVAYA -> {
                // Prime the transparent surface and bloom targets once, ahead of the first drop.
                intro?.awaitDone()
                delay(1_000)
                if (controls.phase.value is ChantSession.Phase.Setup) warmCrown = true
            }
            Chant.SHIVA_SHIVA -> {
                // Prepare the reverse direction after the crown reveal, away from its first frame.
                intro?.awaitDone()
                if (controls.phase.value is ChantSession.Phase.Setup) change.prepareSnow()
            }
        }
    }
    // Preload the session's storm after the handoff and once the intro has gone, when its texture uploads won't
    // compete with the reveal or the intro.
    rememberStormAtlas(
        hold = chant == Chant.SHIVA_SHIVA && setup.visuals != Visuals.Off && change.handoff == null && intro?.isDone != false,
    )

    // A line of the start screen giving way (SettingsMotion): 0 is Begin, nearest the button. The count's own line (1)
    // gives way to Settings only: the count panel takes its count over in place, and its words give way inside it.
    val away = if (linesAway) SettingsMotion.Way.GOING else SettingsMotion.Way.COMING
    val countAway = if (showsSettings) SettingsMotion.Way.GOING else SettingsMotion.Way.COMING
    val bottomInset = Stage.bottomInset()
    val footer = (Metrics.footerHeight + Metrics.footerGap + Metrics.footerBottom).dp + bottomInset

    // where the wheel's chosen count stands, for the count panel to take it over in place
    var origin by remember { mutableStateOf(Offset.Zero) }
    var chosenBounds by remember { mutableStateOf(Rect.Zero) }
    /** The Devanagari's foot on screen (px), for where the drops gather. */
    var titleBottom by remember { mutableStateOf<Float?>(null) }
    val dripGap = with(LocalDensity.current) { Metrics.dripGap.dp.toPx() }

    // the lettering takes the chant's tones, eased to the other's as it changes (iOS: withAnimation on ChantSwitch's tone)
    val ink = animateInk(change.tone, seconds = 2 * change.effect.titlePace)
    CompositionLocalProvider(LocalInk provides InkPalette.of(change.tone)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .onSizeChanged { viewport = Size(it.width.toFloat(), it.height.toFloat()) }
                .onGloballyPositioned { origin = it.positionInRoot() },
        ) {
            val titleTop = Stage.y(Stage.Setup.titleY, maxHeight)
            val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            val waveOrigin = waveOrigin(aum, screen)
            // the controls' wave, on the screen in dp (as iOS's in points), for how far a landing's light has to travel
            val wave = ChantChange(since = 0.0, size = Size(maxWidth.value, maxHeight.value), origin = waveOrigin, effect = change.effect)
            // The panels sit over a dark veil. Hold the painting there so the UI has the frame budget.
            val panelMounted = settings != SettingsOverlay.HIDDEN || countPanel != CountPanel.Closed
            val backdropPlayback = if (panelMounted) Playback.PAUSED else skyPlayback
            change.blizzard?.takeIf { it.clip == BlizzardPlayback.Clip.BAKED }?.let { movie ->
                val aspect = movie.clip.width.toFloat() / movie.clip.height
                BakedBlizzard(
                    movie, Modifier.align(Alignment.Center).fillMaxSize().requiredWidth(maxOf(maxWidth, maxHeight * aspect)),
                )
            }
            // unseen while the intro plays over it, then the live rim taking over from the intro's picture
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = intro?.skyShown() ?: 1f
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
            ) {
                Backdrop(change, aum, screen, waveOrigin, backdropPlayback, warmCrown) {
                    // where the drop gathers, in the painting's image px: just beneath the title's foot
                    val y = ((titleBottom ?: (screen.height * 0.15f)) + dripGap) / screen.height
                    KindlePlacement.imageY(aum, y.toDouble(), Stage.kindleY)
                }
            }
            change.blizzard?.let { blizzard ->
                Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
                    BlizzardWeather(
                        blizzard, if (change.isSnowing) BlizzardWeather.Weather.SNOWING else BlizzardWeather.Weather.CLEAR,
                    )
                }
            }

            TitleAndPlan(
                setup, controls, change, light, wave, countPanel, ink, intro,
                titleTop = titleTop, footer = footer, away = away, countAway = countAway, panelMounted = panelMounted,
                titleBottom = titleBottom, originY = { origin.y },
                changeChant = ::changeChant, openCountPanel = ::openCountPanel,
                onTitleBottom = { titleBottom = it }, onChosenBounds = { chosenBounds = it },
                // they leave TalkBack while Settings or the count panel shows (each takes the taps)
                modifier = if (showsSettings || countPanel != CountPanel.Closed) Modifier.clearAndSetSemantics {} else Modifier,
            )

            // Settings and the count panel lie under the same veil, the picture faint beneath it
            val veil by animateFloatAsState(
                if (linesAway) SettingsMotion.veil.toFloat() else 0f,
                SettingsMotion.veil(away.reversed),
                label = "veil",
            )
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil }.background(Color.Black))
            if (settingsPrepared || settings != SettingsOverlay.HIDDEN) {
                // The precomposed overlay keeps its last palette until it is opened.
                CompositionLocalProvider(LocalInk provides InkPalette.of(settingsChant)) {
                    SettingsScreen(
                        setup.plan.lengthOptions, setup.visuals, setup.afterChant,
                        controls, reminder, settings, titleTop = titleTop, footerHeight = footer,
                    )
                }
            }
            // the count panel, its chosen count where the wheel showed it, its name where the chant's stood
            if (countPanel != CountPanel.Closed) {
                CountPanelScreen(
                    setup.plan, controls, countPanel, { countPanel = it },
                    center = { chosenBounds.center - origin },
                    titleTop = titleTop,
                    footerTop = maxHeight - (Metrics.footerHeight + Metrics.footerBottom).dp - bottomInset,
                    debugSwipe = debugCountsSwipe,
                )
            }

            WithAnimatedInk(ink) {
                SettingsLink(
                    if (linesAway) LinkShows.BACK else LinkShows.SETTINGS,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = Metrics.footerBottom.dp + bottomInset)
                        .introLine(intro, IntroLine.FOOTER)
                        .focusRequester(footerFocus)
                        .focusable(),
                    enabled = linesAway || !change.isBusy,
                    toggle = ::footerLink,
                )
            }
        }
    }
}

/**
 * The start screen's reminder (iOS: SetupView's `@State reminder`), asking for the permission to notify through the
 * activity when the switch is first turned on.
 */
@Composable
private fun rememberChantReminder(): ChantReminder {
    val context = LocalContext.current.applicationContext
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val answer = remember { Channel<Boolean>(Channel.CONFLATED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answer.trySend(it) }
    return remember {
        // only asked on Android 13 and later: before, the permission is granted with the app
        val store = ReminderStore.of(context)
        val center = ReminderCenter(context, store) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@ReminderCenter ChantReminder.Answer.DENIED
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            when {
                answer.receive() -> ChantReminder.Answer.GRANTED
                // refused with Back or a tap outside: Android shows the rationale only after a refusal it counts
                activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity, Manifest.permission.POST_NOTIFICATIONS,
                ) -> ChantReminder.Answer.DISMISSED
                else -> ChantReminder.Answer.DENIED
            }
        }
        ChantReminder(center, store, scope)
    }
}

/** The opposite way: the veil comes as the start screen's lines go. */
private val SettingsMotion.Way.reversed: SettingsMotion.Way
    get() = if (this == SettingsMotion.Way.GOING) SettingsMotion.Way.COMING else SettingsMotion.Way.GOING

/** A soft tap as the chant changes (iOS: `.sensoryFeedback(.impact(flexibility: .soft, intensity: 0.6))`). */
@Composable
private fun ChantFeedback(chant: Chant) = SensoryFeedback(chant, Feedback.SOFT_IMPACT)

/** A light tick as the plan changes: its measure, or the count chosen (the wheel's, and the count panel's as it turns). */
@Composable
private fun PlanFeedback(plan: SessionPlan) = SensoryFeedback(plan.measure to plan.target, Feedback.SELECTION)
