package app.chant.aumnamahshivaya.ui.setup

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.animation.frameTime
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.debug.DebugLaunch
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.BakedBlizzard
import app.chant.aumnamahshivaya.graphics.BlizzardPlayback
import app.chant.aumnamahshivaya.graphics.BlizzardWeather
import app.chant.aumnamahshivaya.graphics.KailashLight
import app.chant.aumnamahshivaya.graphics.KailashTuning
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.KindleRenderer
import app.chant.aumnamahshivaya.graphics.KindleSky
import app.chant.aumnamahshivaya.graphics.MeditationSky
import app.chant.aumnamahshivaya.graphics.ShivaBackdrop
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.graphics.liveBlizzardBackdropOpacity
import app.chant.aumnamahshivaya.graphics.rememberStormAtlas
import app.chant.aumnamahshivaya.reminders.ChantReminder
import app.chant.aumnamahshivaya.reminders.ReminderCenter
import app.chant.aumnamahshivaya.reminders.ReminderStore
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.ChantPreferences.Visuals
import app.chant.aumnamahshivaya.session.ChantSession.Readiness
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.theme.InkPalette
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.ChantIcon
import app.chant.aumnamahshivaya.ui.components.Feedback
import app.chant.aumnamahshivaya.ui.components.Lit
import app.chant.aumnamahshivaya.ui.components.SensoryFeedback
import app.chant.aumnamahshivaya.ui.components.LettingGo
import app.chant.aumnamahshivaya.ui.components.dissolve
import app.chant.aumnamahshivaya.ui.components.onLettering
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.SettingsOverlay
import app.chant.aumnamahshivaya.ui.settings.SettingsScreen
import app.chant.aumnamahshivaya.ui.opening.Intro
import app.chant.aumnamahshivaya.ui.opening.IntroLine
import app.chant.aumnamahshivaya.ui.settings.settingsAway
import app.chant.aumnamahshivaya.ui.setup.change.ChantChange
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import app.chant.aumnamahshivaya.ui.setup.change.snowBackdropReveal
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanel
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanelScreen
import app.chant.aumnamahshivaya.ui.setup.counts.ValueWheel
import app.chant.aumnamahshivaya.ui.setup.counts.estimate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

private typealias Metrics = Tokens.Layout.Setup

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
                    KindleRenderer.imageY(aum, y.toDouble(), Stage.kindleY)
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

/**
 * The title and the plan (iOS: SetupView's `titleAndPlan(in:at:wave:)`): the chant's name, the count's controls crossing
 * over in the wave's light as it reaches them, why the last session stopped if it failed, Begin, and the thread of light
 * the drops are drawn down. They are drawn while light passes or the chant changes (each frame while it changes, 30 a
 * second otherwise), and stand between. `titleBottom` is the Devanagari's foot on screen (px; `onTitleBottom` reports
 * it), `originY` the screen's top in the root (px).
 */
@Composable
private fun TitleAndPlan(
    setup: ChantSession.Phase.Setup,
    controls: ChantControls,
    change: ChantSwitch,
    light: StartScreenLight,
    wave: ChantChange,
    countPanel: CountPanel,
    ink: State<InkPalette>,
    intro: Intro?,
    titleTop: Dp,
    footer: Dp,
    away: SettingsMotion.Way,
    countAway: SettingsMotion.Way,
    panelMounted: Boolean,
    titleBottom: Float?,
    originY: () -> Float,
    changeChant: () -> Unit,
    openCountPanel: () -> Unit,
    onTitleBottom: (Float) -> Unit,
    onChosenBounds: (Rect) -> Unit,
    modifier: Modifier,
) {
    val titleReach = with(LocalDensity.current) { TITLE_REACH.toPx() }
    val frame = frameTime(
        paused = panelMounted || (change.handoff == null && light.state == StartScreenLight.State.IDLE),
        minimumInterval = 1.0 / 30,
    )
    val currentWave = rememberUpdatedState(wave)
    val lights = remember(change, light) { FrameLight(change, light, frame, currentWave) }
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(bottom = footer),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Title(
                setup.plan.chant, change,
                crossing = { lights.crossing.value }, gather = { lights.gather.value }, pour = { lights.pour.value },
                Modifier
                    .onGloballyPositioned { onTitleBottom(it.boundsInRoot().bottom - titleReach) }
                    // the name's tap reaches 12 dp beyond it, as on iOS
                    .padding(top = (titleTop - TITLE_REACH).coerceAtLeast(0.dp))
                    .settingsAway(away, fromButton = 2)
                    .introLine(intro, IntroLine.TITLE),
                changeChant = changeChant,
            )
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.settingsAway(countAway, fromButton = 1).introLine(intro, IntroLine.COUNT),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ChantCountChoices(
                        setup.plan, setup.readiness, controls, lights, wave, countPanel, openCountPanel, onChosenBounds,
                    )
                    Failure(setup.readiness)
                }
                Spacer(Modifier.height(Metrics.controlsGap.dp))
                WithAnimatedInk(ink) {
                    BeginButton(
                        lit = { lights.begin.value },
                        enabled = setup.readiness is Readiness.Ready && !change.beginBlocked,
                        onClick = { if (!change.beginBlocked) controls.begin() },
                        Modifier.settingsAway(away, fromButton = 0).introLine(intro, IntroLine.BEGIN),
                    )
                }
            }
        }
        // the thread of light the drops are drawn down, from the title's letters to where they gather
        titleBottom?.let { bottom ->
            Thread(
                phase = { lights.thread.value },
                Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (bottom - THREAD_RISE.toPx() - originY()).roundToInt()) }
                    .settingsAway(away, fromButton = 2)
                    .introLine(intro, IntroLine.TITLE),
            )
        }
    }
}

/** Where the change's wave starts (fractions of the screen): where Aum's drop lands on the stone. */
private fun waveOrigin(aum: AumTuning, screen: Size): Offset {
    if (screen.width <= 0 || screen.height <= 0) return Offset(0.5f, 0.5f)
    val hit = KindleRenderer.dropImpact(aum, screen.width.toDouble(), screen.height.toDouble(), Stage.kindleY)
    return Offset(hit.x / screen.width, hit.y / screen.height)
}

/**
 * Keep both chant layouts ready so revealing a chant only fades its controls in. Only the current chant can edit
 * the plan or position the count panel. Each one's estimate is worked out as `readiness` changes, so it shows once the
 * timings have loaded.
 */
@Composable
private fun ChantCountChoices(
    plan: SessionPlan,
    readiness: Readiness,
    controls: ChantControls,
    lights: FrameLight,
    wave: ChantChange,
    countPanel: CountPanel,
    openCountPanel: () -> Unit,
    onChosenBounds: (Rect) -> Unit,
) {
    val shivaOpacity = animateFloatAsState(
        if (plan.chant == Chant.SHIVA_SHIVA) 1f else 0f,
        changing(Stage.Setup.numberY, wave), label = "chantControls",
    )
    val unlit = remember { Lit() }
    Box(contentAlignment = Alignment.Center) {
        for (chant in Chant.entries) key(chant) {
            val selected = chant == plan.chant
            val shown = remember(plan, chant) { plan.copy(chant = chant) }
            // what it comes to, from its chant's timings once they have loaded
            val estimate = remember(shown, readiness) { estimate(shown, controls) }
            fun opacity() = if (chant == Chant.SHIVA_SHIVA) shivaOpacity.value else 1f - shivaOpacity.value
            var bounds by remember { mutableStateOf(Rect.Zero) }
            LaunchedEffect(selected, bounds) {
                if (selected && bounds != Rect.Zero) onChosenBounds(bounds)
            }
            Box(
                Modifier
                    .zIndex(if (selected) 1f else 0f)
                    .graphicsLayer { alpha = opacity() }
                    .then(if (selected) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                CompositionLocalProvider(LocalInk provides InkPalette.of(chant)) {
                    CountChoice(
                        shown, controls, estimate,
                        number = { if (opacity() > 0f) lights.number.value else unlit },
                        words = { if (opacity() > 0f) lights.words.value else unlit },
                        focus = if (countPanel == CountPanel.Closed) ValueWheel.Focus.WHEEL else ValueWheel.Focus.PANEL,
                        enabled = selected,
                        openCounts = openCountPanel,
                        onChosenBounds = { bounds = it },
                    )
                }
            }
        }
    }
}

/**
 * The pictures drawn, each a chant's (`Picture`): the chant's, or both while one gives way to the other (ChantSwitch's
 * `pictures`), Aum's showing through the snow as it thickens when the snow carries the change (`snowBackdropReveal`).
 * `dropTop` gives where Aum's drops gather (image px).
 */
@Composable
private fun Backdrop(
    change: ChantSwitch, aum: AumTuning, screen: Size, origin: Offset, playback: Playback, warmCrown: Boolean,
    dropTop: () -> Double,
) {
    val snow = change.blizzard.takeIf { change.isSnowing }
    val frame = frameTime(paused = snow == null, minimumInterval = 1.0 / BlizzardWeather.FRAMES_PER_SECOND)
    val aumReveal by remember(snow, frame) {
        derivedStateOf {
            frame.value
            if (snow != null) snowBackdropReveal(snow.elapsed) else 1f
        }
    }
    val holdRim by remember(snow, frame) {
        derivedStateOf {
            frame.value
            snow?.clip == BlizzardPlayback.Clip.BAKED && snow.hasBakedFrame && snow.elapsed < 2.64
        }
    }
    val warming = warmCrown && !change.isActive && change.chant == Chant.AUM_NAMAH_SHIVAYA
    // Hold Aum's surface between switches so the snow reveal can reuse it immediately.
    val keepAum = !change.isActive && change.chant == Chant.SHIVA_SHIVA
    val pictures = when {
        warming -> listOf(Chant.AUM_NAMAH_SHIVAYA, Chant.SHIVA_SHIVA)
        keepAum -> listOf(Chant.SHIVA_SHIVA, Chant.AUM_NAMAH_SHIVAYA)
        else -> change.pictures
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            frame.value
            alpha = if (snow?.hasBakedFrame == true) liveBlizzardBackdropOpacity(snow.elapsed) else 1f
        }.background(Color.Black),
    ) {
        for (chant in pictures) key(chant) {
            val preparing = warming && chant == Chant.SHIVA_SHIVA
            val hidden = preparing || (keepAum && chant == Chant.AUM_NAMAH_SHIVAYA)
            val mask = when {
                hidden -> Modifier.graphicsLayer { alpha = 0f }
                snow == null -> Modifier
                else -> Modifier.graphicsLayer {
                    // Once Aum is opaque, Kailash can stay mounted but invisible.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = when (chant) {
                        Chant.AUM_NAMAH_SHIVAYA -> aumReveal
                        Chant.SHIVA_SHIVA -> if (aumReveal >= 1f) 0f else 1f
                    }
                }
            }
            Box(Modifier.fillMaxSize().then(mask)) {
                val picturePlayback = when {
                    hidden || (chant == Chant.AUM_NAMAH_SHIVAYA && holdRim) -> Playback.PAUSED
                    playback == Playback.PLAYING -> change.picturePlayback(chant)
                    else -> playback
                }
                Picture(chant, change, aum, screen, origin, picturePlayback, preparing, dropTop)
            }
        }
    }
}

/**
 * A chant's picture (iOS: SetupView's `picture`): Aum's resting rim and its drops (only the tapped one while it carries
 * the change), or Shiva's painting and its crown reveal. Each frame reads the start screen's clock as it is drawn.
 */
@Composable
private fun Picture(
    chant: Chant, change: ChantSwitch, aum: AumTuning, screen: Size, origin: Offset, playback: Playback, preparing: Boolean,
    dropTop: () -> Double,
) {
    when (chant) {
        Chant.AUM_NAMAH_SHIVAYA -> KindleSky(
            playback, resolution = SkyView.Resolution.ARTWORK_1080,
            maxFramesPerSecond = if (change.isActive) 30 else 60,
        ) {
            KindleLight.resting(
                aum.timings, frameSeconds() - change.restingSince, dropTop = dropTop(), only = change.tappedDrop,
            )
        }
        Chant.SHIVA_SHIVA -> ShivaBackdrop(playback = playback, resolution = SkyView.Resolution.ARTWORK_900) {
            val now = frameSeconds()
            val since = if (preparing) 0.0 else change.crownRevealAt?.let { now - it }
            val reveal = since?.let {
                ChantChange(since = it, size = screen, origin = origin, effect = ChantChange.Effect.CROWN).kailashReveal
            }
            MeditationSky.State(light = KailashLight.startScreen.copy(gust = change.gustAge(now)), reveal = reveal)
        }
    }
}

/** The lettering's tones easing to `chant`'s over `seconds` (iOS: the ink, animated as ChantSwitch's tone changes). */
@Composable
private fun animateInk(chant: Chant, seconds: Double): State<InkPalette> {
    val mix = animateFloatAsState(
        if (chant == Chant.SHIVA_SHIVA) 1f else 0f, easeInOut(seconds), label = "ink",
    )
    return remember(mix) {
        val aum = InkPalette.of(Chant.AUM_NAMAH_SHIVAYA)
        val shiva = InkPalette.of(Chant.SHIVA_SHIVA)
        derivedStateOf {
            val fraction = mix.value
            when (fraction) {
                0f -> aum
                1f -> shiva
                else -> InkPalette(
                    lerp(aum.accent, shiva.accent, fraction),
                    lerp(aum.light, shiva.light, fraction),
                    lerp(aum.glint, shiva.glint, fraction),
                    lerp(aum.ring, shiva.ring, fraction),
                )
            }
        }
    }
}

/** Only Begin and the footer follow the interpolated palette. The backdrops and already-colored titles stay out of it. */
@Composable
private fun WithAnimatedInk(ink: State<InkPalette>, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInk provides ink.value, content = content)
}

/** How a control's words change as the wave reaches it (`atY`, a fraction of the screen): they cross over in its light. */
private fun changing(atY: Double, wave: ChantChange): FiniteAnimationSpec<Float> {
    val pace = wave.effect.titlePace
    val offset = wave.arrival(atY) - wave.effect.titleDelay
    return easeInOut(1.1 * pace, delay = maxOf(offset - 0.3 * pace, 0.0))
}

/** A start screen's line coming in after the intro (IntroLine), away until it leaves. */
private fun Modifier.introLine(intro: Intro?, line: IntroLine): Modifier =
    if (intro == null) this else dissolve({ intro.lineAway(line) }, rise = line.rise, spread = line.spread, blur = line.blur)

/** How far the name's tap reaches beyond its letters (iOS: its content shape, inset by -12 pt). */
private val TITLE_REACH = 12.dp

/** How far up into the Devanagari the drops' thread starts (iOS: 6 pt above its foot). */
private val THREAD_RISE = 6.dp

/**
 * The light over the title and the plan at each renewed frame (`frame`): StartScreenLight's moment worked out once, and
 * each part read from it (the title's, the thread's, the light at each control's height, the title's crossing) its own
 * derived state, so what reads one is drawn or composed again only as that part changes. The title's glints and the
 * thread read theirs as they are drawn, and so do the controls (CountChoice, BeginButton), so passing light composes
 * nothing but its coming and going; each control's light is the one it shows (`Lit.onLettering`, `Lit.onBegin`), so
 * light that has gone by compares equal to none and draws nothing again.
 */
private class FrameLight(change: ChantSwitch, light: StartScreenLight, frame: State<Long>, wave: State<ChantChange>) {
    private val moment = derivedStateOf { light.moment(at = frame.value / 1e9, wave.value) }
    val gather = derivedStateOf { moment.value.gather }
    val pour = derivedStateOf { moment.value.pour }
    val thread = derivedStateOf { moment.value.thread }
    val number = derivedStateOf { moment.value.light(Stage.Setup.numberY).onLettering }
    val words = derivedStateOf { moment.value.light(Stage.Setup.wordsY).onLettering }
    val begin = derivedStateOf { moment.value.light(Stage.Setup.beginY).onBegin }
    val crossing = derivedStateOf { TitleCrossing.at(change.titleTime(frame.value / 1e9)) }
}

/** How far the old name has dissolved (`out`) and the new one gathered (`into`), 0 … 1: both 1 between changes. */
private data class TitleCrossing(val out: Double, val into: Double) {
    companion object {
        /** At `time` seconds into the title's change, at its pace (ChantSwitch.titleTime). */
        fun at(time: Double) = TitleCrossing(
            out = smoothstep(0.0, 1.65, time),
            into = smoothstep(0.65, ChantSwitch.titleGatheredAt, time),
        )
    }
}

/**
 * The drops' thread of light (DripThread), from just inside the title's foot down to where the drops gather, its phase
 * read as it is drawn.
 */
@Composable
private fun Thread(phase: () -> Double?, modifier: Modifier) {
    DripThread(length = THREAD_RISE + Metrics.dripGap.dp, phase, modifier)
}

/** The opposite way: the veil comes as the start screen's lines go. */
private val SettingsMotion.Way.reversed: SettingsMotion.Way
    get() = if (this == SettingsMotion.Way.GOING) SettingsMotion.Way.COMING else SettingsMotion.Way.GOING

/**
 * The chant's name and its Devanagari (iOS: `title(change:gather:pour:)`): a tap changes chant. While it changes, the
 * old one spreads and fades as the new one gathers in its place (`crossing`). Before each drop, light gathers in it
 * (`gather`, `pour`), read as the title is drawn.
 */
@Composable
private fun Title(
    chant: Chant,
    change: ChantSwitch,
    crossing: () -> TitleCrossing,
    gather: () -> Double,
    pour: () -> Double,
    modifier: Modifier,
    changeChant: () -> Unit,
) {
    Box(
        modifier
            .clickable(onClick = changeChant)
            .clearAndSetSemantics {
                contentDescription = chant.title
                role = Role.Button
                onClick("Switch to ${chant.other.title}") { changeChant(); true }
            }
            .padding(TITLE_REACH),
        contentAlignment = Alignment.Center,
    ) {
        // Both names are ready before the tap, with only the current name drawn between switches.
        for (name in Chant.entries) key(name) {
            MantraTitle(
                name,
                Modifier.zIndex(if (name == chant) 1f else 0f).dissolve(
                    amount = {
                        when (name) {
                            change.leaving -> crossing().out.toFloat()
                            chant -> (1 - crossing().into).toFloat()
                            else -> 1f
                        }
                    },
                    rise = 0f, spread = 0.12f, blur = 0f,
                ),
                gather = { if (name == chant) gather() else 0.0 },
                pour = { if (name == chant) pour() else 0.0 },
            )
        }
    }
}

/** A soft tap as the chant changes (iOS: `.sensoryFeedback(.impact(flexibility: .soft, intensity: 0.6))`). */
@Composable
private fun ChantFeedback(chant: Chant) = SensoryFeedback(chant, Feedback.SOFT_IMPACT)

/** Why the last session stopped, if it failed. */
@Composable
private fun Failure(readiness: Readiness) {
    val failure = when (readiness) {
        Readiness.Loading -> null
        is Readiness.Ready -> readiness.failure
        is Readiness.Unavailable -> readiness.failure
    } ?: return
    InkText(
        failure.message, Tokens.Typography.caption,
        LocalInk.current.light.copy(alpha = Tokens.Emphasis.Text.soft.toFloat()), Modifier.padding(top = 4.dp),
    )
}

/** A light tick as the plan changes: its measure, or the count chosen (the wheel's, and the count panel's as it turns). */
@Composable
private fun PlanFeedback(plan: SessionPlan) = SensoryFeedback(plan.measure to plan.target, Feedback.SELECTION)

/** Which word the footer's link shows: Settings, or Back from Settings or the count panel. */
private enum class LinkShows { SETTINGS, BACK }

/**
 * The footer's link, Settings ⇄ Back (iOS: SettingsLink): the one lifts and dissolves (its gear turning away) as the
 * other gathers in its place from below; going back, the same downward. Each is centred on its own, like the chant's
 * name as it changes, with a soft tap (iOS: `.impact(flexibility: .soft, intensity: 0.45)`). Settings can't be opened
 * while the chant changes (`enabled`).
 */
@Composable
private fun SettingsLink(shows: LinkShows, modifier: Modifier, enabled: Boolean, toggle: () -> Unit) {
    val ink = LocalInk.current
    val open = shows == LinkShows.BACK
    val settingsGone = animateFloatAsState(
        if (open) 1f else 0f, SettingsMotion.link(if (open) SettingsMotion.Way.GOING else SettingsMotion.Way.COMING),
        label = "settingsWord",
    )
    val backGone = animateFloatAsState(
        if (open) 0f else 1f, SettingsMotion.link(if (open) SettingsMotion.Way.COMING else SettingsMotion.Way.GOING),
        label = "backWord",
    )
    SensoryFeedback(shows, Feedback.SOFT_IMPACT)
    val label = if (open) "Back" else "Settings"
    val color = ink.accent(Tokens.Emphasis.Accent.normal)
    val icon = with(LocalDensity.current) { 18.sp.toDp() }
    Box(
        modifier
            .heightIn(min = Metrics.footerHeight.dp)
            .clickable(enabled = enabled, onClick = toggle)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (enabled) onClick { toggle(); true } else disabled()
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.dissolve({ settingsGone.value }, rise = 10f, spread = 0.08f, blur = 3f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChantIcon(ChantIcon.Symbol.SETTINGS, icon, color, Modifier.graphicsLayer { rotationZ = 90 * settingsGone.value })
            InkText("Settings", Tokens.Typography.label, color)
        }
        Row(
            Modifier.dissolve({ backGone.value }, rise = -10f, spread = 0.08f, blur = 3f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChantIcon(
                ChantIcon.Symbol.CHEVRON_LEFT, icon, color, Modifier.graphicsLayer { translationX = 8.dp.toPx() * backGone.value },
            )
            InkText("Back", Tokens.Typography.label, color)
        }
    }
}
