package app.chant.aumnamahshivaya.session

import android.content.SharedPreferences
import androidx.core.content.edit
import app.chant.aumnamahshivaya.chant.Chant
import kotlin.math.roundToLong

/**
 * The listener's settings and the start screen's choices, kept between launches under the keys earlier versions used,
 * as iOS's ChantPreferences: each change is saved as it is made. Anything unsaved takes its default. What earlier betas
 * saved otherwise is rewritten under the current keys as it is made (`migrate`), so the settings read only those.
 */
internal class ChantPreferences(
    private val store: SharedPreferences,
    /** The wall clock, in milliseconds since 1970: the finish of a result kept by an earlier version, read now. */
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Which measures the start screen offers beneath its number, saved as iOS saves it ("both", "count", "minutes"). */
    enum class LengthOptions(val key: String, val title: String) {
        ROUNDS_OR_MINUTES("both", "Rounds or minutes"),
        ROUNDS("count", "Rounds"),
        MINUTES("minutes", "Minutes"),
    }

    /**
     * How long the session's visuals play: throughout, for its first few rounds (then it settles into stillness), or not
     * at all (the picture stays still). A run captures them at Begin.
     */
    sealed interface Visuals {
        data object Throughout : Visuals

        data class First(val rounds: Int) : Visuals {
            init {
                require(rounds > 0)
            }
        }

        data object Off : Visuals
    }

    /** What follows the chant on the closing screen: "Shanti", or a meditation timer counting up. */
    enum class AfterChant { SHANTI, MEDITATION_TIMER }

    // before any setting is read from the store
    init {
        migrate()
    }

    /**
     * The chant the start screen shows, kept only while the app runs: every launch opens on Aum Namah Shivaya, whose
     * rim the intro's picture glides onto (Intro).
     */
    var chant: Chant = Chant.AUM_NAMAH_SHIVAYA

    /** The measure last picked on the start screen, rounds or minutes, which it opens in. */
    var pickedMeasure: SessionPlan.Measure =
        SessionPlan.Measure.entries.firstOrNull { it.storageKey == store.getString(MEASURE, null) }
            ?: SessionPlan.Measure.ROUNDS
        set(value) {
            field = value
            store.edit { putString(MEASURE, value.storageKey) }
        }

    var lengthOptions: LengthOptions =
        LengthOptions.entries.firstOrNull { it.key == store.getString(LENGTH_OPTIONS, null) } ?: LengthOptions.ROUNDS_OR_MINUTES
        set(value) {
            field = value
            store.edit { putString(LENGTH_OPTIONS, value.key) }
        }

    var visuals: Visuals = loadVisuals()
        set(value) {
            field = value
            saveVisuals(value)
        }

    var afterChant: AfterChant =
        if (store.getBoolean(AFTER_CHANT, false)) AfterChant.MEDITATION_TIMER else AfterChant.SHANTI
        set(value) {
            field = value
            store.edit { putBoolean(AFTER_CHANT, value == AfterChant.MEDITATION_TIMER) }
        }

    /**
     * The count chosen for each chant in each measure, keyed and saved as iOS keys them ("aumNamahShivaya.rounds": 108),
     * 0 for the loop.
     */
    var chosenCounts: Map<String, Int> = buildMap {
        for (key in targetKeys) {
            if (store.contains(key)) put(key, store.getInt(key, 0))
        }
    }
        set(value) {
            field = value
            store.edit {
                for (key in targetKeys) value[key]?.let { putInt(key, it) }
            }
        }

    /**
     * The counts offered for each measure, in order. Each list is saved under iOS's key ("roundChoices",
     * "minuteChoices", its counts joined by commas) once it is changed; read back in order, each once and positive, or
     * the defaults when none was saved (or none is left).
     */
    var choices: Map<SessionPlan.Measure, List<Int>> =
        SessionPlan.Measure.entries.associateWith { savedCounts(it) ?: defaultChoices.getValue(it) }
        set(value) {
            val old = field
            field = value
            store.edit {
                for ((measure, counts) in value) {
                    if (old[measure] != counts) putString(measure.choicesKey, counts.joinToString(","))
                }
            }
        }

    /** The result the closing screen shows until Return, so it survives the app being closed. */
    var result: ChantSession.Result? = loadResult()
        set(value) {
            field = value
            saveResult(value)
        }

    /** A saved list of counts, in order and each once; null if none was saved (or none is left). */
    private fun savedCounts(measure: SessionPlan.Measure): List<Int>? =
        store.getString(measure.choicesKey, null)
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.filter { it > 0 }
            ?.distinct()
            ?.sorted()
            ?.takeIf { it.isNotEmpty() }

    /** Saved as iOS saves it: the mode's name and, for the first few rounds, how many. */
    private fun loadVisuals(): Visuals {
        val rounds = store.getInt(VISUAL_ROUNDS, 3).coerceIn(1, 999)
        return when (store.getString(VISUALS, null)) {
            "throughout" -> Visuals.Throughout
            "firstFew" -> Visuals.First(rounds)
            "off" -> Visuals.Off
            else -> Visuals.First(rounds)
        }
    }

    private fun saveVisuals(visuals: Visuals) {
        store.edit {
            val name = when (visuals) {
                Visuals.Throughout -> "throughout"
                is Visuals.First -> {
                    putInt(VISUAL_ROUNDS, visuals.rounds)
                    "firstFew"
                }
                Visuals.Off -> "off"
            }
            putString(VISUALS, name)
        }
    }

    /**
     * Saved in whole milliseconds, as earlier versions saved it. A result kept by a version that didn't save its finish
     * is read as finishing now, so its meditation timer counts from here: from each launch until Return, as before, so
     * it is read so rather than rewritten once (`migrate`), which would hold it to the first launch's.
     */
    private fun loadResult(): ChantSession.Result? {
        val chant = Chant.entries.firstOrNull { it.name == store.getString(RESULT_CHANT, null) } ?: return null
        val count = store.getInt(RESULT_COUNT, 0)
        val milliseconds = store.getLong(RESULT_ELAPSED, -1)
        val finishedAt = store.getLong(RESULT_FINISHED_AT, -1).takeIf { it >= 0 } ?: now()
        return if (count > 0 && milliseconds >= 0) ChantSession.Result(chant, count, milliseconds / 1_000.0, finishedAt) else null
    }

    private fun saveResult(result: ChantSession.Result?) {
        store.edit {
            if (result == null) {
                remove(RESULT_CHANT)
                remove(RESULT_COUNT)
                remove(RESULT_ELAPSED)
                remove(RESULT_FINISHED_AT)
            } else {
                putString(RESULT_CHANT, result.chant.name)
                putInt(RESULT_COUNT, result.count)
                putLong(RESULT_ELAPSED, (result.seconds * 1_000).roundToLong())
                putLong(RESULT_FINISHED_AT, result.finishedAt)
            }
        }
    }

    /**
     * Rewrites what earlier betas saved under the current keys, once, as the preferences are made (an upgrading
     * listener's settings come out the same): the former stillness switch as the visuals' mode, and the counts chosen
     * under Android's earlier keys ("AUM_NAMAH_SHIVAYA.COUNT") under iOS's ("aumNamahShivaya.rounds"). A result saved
     * without its finish is left to `loadResult`.
     */
    private fun migrate() {
        val legacyCounts = Chant.entries.flatMap { chant ->
            SessionPlan.Measure.entries.map { measure -> legacyCountKey(chant, measure) to SessionPlan.targetKey(chant, measure) }
        }.filter { (legacy, _) -> store.contains(legacy) }
        if (!store.contains(LEGACY_AUTO_STILLNESS) && legacyCounts.isEmpty()) return
        store.edit {
            if (store.contains(LEGACY_AUTO_STILLNESS)) {
                // the switch decided only while the visuals' mode wasn't saved (on: the first few rounds, off: throughout)
                if (store.getString(VISUALS, null) !in VISUALS_NAMES) {
                    putString(VISUALS, if (store.getBoolean(LEGACY_AUTO_STILLNESS, true)) "firstFew" else "throughout")
                }
                remove(LEGACY_AUTO_STILLNESS)
            }
            for ((legacy, current) in legacyCounts) {
                if (!store.contains(current)) putInt(current, store.getInt(legacy, 0))
                remove(legacy)
            }
        }
    }

    companion object {
        /**
         * The counts the start screen offers at first; the listener adds to and takes from them (CountPanel). Rounds
         * follow the mala: 11 (the Rudras, Shiva's eleven forms), 21, a quarter mala (27), a half (54), a full mala
         * (108), two (216), and 1,008 (the names of the Shiva Sahasranama).
         */
        val defaultChoices: Map<SessionPlan.Measure, List<Int>> = mapOf(
            SessionPlan.Measure.ROUNDS to listOf(11, 21, 27, 54, 108, 216, 1008),
            SessionPlan.Measure.MINUTES to listOf(5, 10, 15, 20, 30, 45, 60, 90, 120),
        )

        private const val MEASURE = "mode"
        private const val LENGTH_OPTIONS = "durationOptions"
        private const val VISUALS = "chantAnimation"
        private const val VISUAL_ROUNDS = "animatedRepetitions"
        /** The visuals' modes, as saved under VISUALS. */
        private val VISUALS_NAMES = setOf("throughout", "firstFew", "off")
        private const val AFTER_CHANT = "showsPostChantTimer"
        /** The earlier switch: settle into stillness after the first rounds, or not. */
        private const val LEGACY_AUTO_STILLNESS = "autoStillness"
        private const val RESULT_CHANT = "result.chant"
        private const val RESULT_COUNT = "result.count"
        private const val RESULT_ELAPSED = "result.elapsed"
        private const val RESULT_FINISHED_AT = "result.finishedAt"

        /** A measure's name in Android's saved keys (the measure picked): rounds under their earlier name, COUNT. */
        private val SessionPlan.Measure.storageKey: String
            get() = when (this) {
                SessionPlan.Measure.ROUNDS -> "COUNT"
                SessionPlan.Measure.MINUTES -> "MINUTES"
            }

        /** Where `chosenCounts` keeps each chant's count in each measure, as iOS keys them. */
        private val targetKeys: List<String> = Chant.entries.flatMap { chant ->
            SessionPlan.Measure.entries.map { measure -> SessionPlan.targetKey(chant, measure) }
        }

        /** Where earlier betas saved a chosen count ("AUM_NAMAH_SHIVAYA.COUNT"), until `migrate`. */
        private fun legacyCountKey(chant: Chant, measure: SessionPlan.Measure) = "${chant.name}.${measure.storageKey}"

        /** Where a measure's list of counts is saved, under iOS's keys. */
        private val SessionPlan.Measure.choicesKey: String
            get() = when (this) {
                SessionPlan.Measure.ROUNDS -> "roundChoices"
                SessionPlan.Measure.MINUTES -> "minuteChoices"
            }

    }
}
