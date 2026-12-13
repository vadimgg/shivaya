package app.chant.aumnamahshivaya

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.SessionPlan

/**
 * The debug launch's options, read in one place from the launching intent's extras, only in a debuggable build, with
 * iOS's names (iOS: DebugLaunch, from its launch arguments):
 * `chant` (string, Chant.key: "aumNamahShivaya" or "shivaShiva") opens on that chant; `loop` (string, "rounds" or
 * "minutes") sets that measure and the loop; `autostart` (float seconds) begins and jumps the recording there, with
 * `mute` (boolean) silent, `paused` (boolean) paused 1.5 s after; `freeze` (float seconds) begins and holds the session's
 * screen still at that moment, silent; `controls` (boolean) shows the session's controls
 * for as long as it lasts, and `dim` (boolean) dims it 1 s after its screen appears (each session's, as iOS's);
 * `closing` (int count) opens the closing screen with that count; `settings` (boolean) opens Settings once the start
 * screen shows;
 * `counts` (boolean) opens the count panel 1.5 s after, and with it, a beat (1.5 s) apart, as taps would:
 * `countsSelect` (int) chooses that count, `countsAdd` (int) sets it on dials for a new count and then adds it,
 * `countsChangeTo` (int) sets dials changing the chosen count to it and then saves it, `countsAdding` (boolean) sets
 * dials for a new count, or `countsChange` (boolean) dials changing the chosen one, `countsRemove` (boolean) takes the
 * chosen count off the list, `countsClose` (boolean) closes the panel; and `countsSwipe` (float dp) holds the reel
 * that far into a swipe, 1.5 s after the panel opens;
 * `settingsEvery` (float seconds) opens and closes Settings again and again, and `switchEvery` (float seconds) changes
 * chant again and again, for as long as the start screen shows (StartScreenDebug).
 * For example (`-S` restarts the app; a running app takes them only with `-f 0x20000000`, FLAG_ACTIVITY_SINGLE_TOP, as
 * a plain `am start` brings it to the front without handing it the intent):
 *
 *     adb shell am start -S -n app.chant.aumnamahshivaya/.MainActivity --es chant shivaShiva --ef autostart 15 --ez mute true
 *
 *     adb shell am start -S -n app.chant.aumnamahshivaya/.MainActivity --ez settings true
 *
 * The service applies the chant and measure before the start screen first shows (ChantSession.debugPlan), the rest
 * once the timings are loaded (ChantSession.debugAutostart, with `freeze`); `settings`, the `counts…`, `settingsEvery` and
 * `switchEvery` are the start screen's (StartScreenDebug), `controls` and `dim` the session screen's (SessionScreen), handed to them
 * by the activity.
 */
internal data class DebugLaunch(
    val chant: Chant? = null,
    val loop: SessionPlan.Measure? = null,
    val autostart: Double? = null,
    val freeze: Double? = null,
    val closing: Int? = null,
    val countsSelect: Int? = null,
    val countsAdd: Int? = null,
    val countsChangeTo: Int? = null,
    val countsSwipe: Double? = null,
    val settingsEvery: Double? = null,
    val switchEvery: Double? = null,
    val flags: Set<Flag> = emptySet(),
) {
    enum class Flag(val key: String) {
        MUTE("mute"), PAUSED("paused"), CONTROLS("controls"), DIM("dim"), SETTINGS("settings"),
        COUNTS("counts"), COUNTS_ADDING("countsAdding"), COUNTS_CHANGE("countsChange"), COUNTS_REMOVE("countsRemove"),
        COUNTS_CLOSE("countsClose"),
    }

    fun has(flag: Flag): Boolean = flag in flags

    /** Whether the start screen follows it: it opens Settings or the count panel, or repeats a tap. */
    val forStartScreen: Boolean get() = has(Flag.SETTINGS) || has(Flag.COUNTS) || repeats

    /** Whether the start screen repeats a tap for as long as it shows: on Settings, or on the chant's name. */
    val repeats: Boolean get() = settingsEvery != null || switchEvery != null

    /** Whether the session screen follows it: it shows the controls, or dims. */
    val forSessionScreen: Boolean get() = has(Flag.CONTROLS) || has(Flag.DIM)

    /**
     * What is left for the screens once the start screen has followed it: the session screen's part, and the repeats
     * (each start screen follows them while it shows), if any.
     */
    fun followedByStartScreen(): DebugLaunch? =
        copy(
            countsSelect = null, countsAdd = null, countsChangeTo = null, countsSwipe = null,
            flags = flags - setOf(
                Flag.SETTINGS, Flag.COUNTS, Flag.COUNTS_ADDING, Flag.COUNTS_CHANGE, Flag.COUNTS_REMOVE, Flag.COUNTS_CLOSE,
            ),
        ).takeIf { it.forSessionScreen || it.repeats }

    companion object {
        /** The options `intent` gives, in a debuggable build; null otherwise, or if it gives none. */
        fun read(context: Context, intent: Intent?): DebugLaunch? {
            if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
            val extras = intent?.extras ?: return null
            val launch = DebugLaunch(
                chant = extras.getString("chant")?.let { key -> Chant.entries.find { it.key == key } },
                loop = extras.getString("loop")?.let {
                    if (it == "minutes") SessionPlan.Measure.MINUTES else SessionPlan.Measure.ROUNDS
                },
                autostart = if (extras.containsKey("autostart")) extras.getFloat("autostart").toDouble() else null,
                freeze = if (extras.containsKey("freeze")) extras.getFloat("freeze").toDouble() else null,
                closing = if (extras.containsKey("closing")) extras.getInt("closing") else null,
                countsSelect = if (extras.containsKey("countsSelect")) extras.getInt("countsSelect") else null,
                countsAdd = if (extras.containsKey("countsAdd")) extras.getInt("countsAdd") else null,
                countsChangeTo = if (extras.containsKey("countsChangeTo")) extras.getInt("countsChangeTo") else null,
                countsSwipe = if (extras.containsKey("countsSwipe")) extras.getFloat("countsSwipe").toDouble() else null,
                settingsEvery = if (extras.containsKey("settingsEvery")) extras.getFloat("settingsEvery").toDouble() else null,
                switchEvery = if (extras.containsKey("switchEvery")) extras.getFloat("switchEvery").toDouble() else null,
                flags = Flag.entries.filter { extras.getBoolean(it.key) }.toSet(),
            )
            return launch.takeIf { it != DebugLaunch() }
        }
    }
}
