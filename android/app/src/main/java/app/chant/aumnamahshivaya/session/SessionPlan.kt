package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.ChantTimeline

/**
 * The start screen's plan, as iOS's SessionPlan: the chant, how its length is measured and how much, and the counts
 * offered for each measure. A value worked out from what is saved (ChantPreferences) and changed here (each change
 * gives a changed plan), so it can be tested apart from the session's phases.
 */
internal data class SessionPlan(
    val chant: Chant,
    /** The measure picked on the start screen; Settings' length options may allow only one (`measure`). */
    val pickedMeasure: Measure,
    /** Settings → Length: which measures the start screen offers. */
    val lengthOptions: ChantPreferences.LengthOptions,
    /** The count chosen for each chant in each measure ("aumNamahShivaya.rounds": 108), 0 for the loop. */
    val chosenCounts: Map<String, Int>,
    /** The counts offered for each measure, in order. */
    val lists: Map<Measure, List<Int>>,
) {
    /** How a session's length is chosen: in rounds, or in minutes. */
    enum class Measure(
        /** The counts a listener can add: up to 9,999 rounds, or 999 minutes. */
        val range: IntRange,
    ) {
        ROUNDS(1..9_999),
        MINUTES(1..999);

        /** Digits enough for its largest count. */
        val places: Int get() = range.last.toString().length

        /**
         * Its word, in lower case: "rounds", "minutes" (capitalised or in capitals where it's shown so; iOS: its
         * `name`, which a Kotlin enum keeps for itself).
         */
        val word: String
            get() = when (this) {
                ROUNDS -> "rounds"
                MINUTES -> "minutes"
            }

        /** The count offered when none has been chosen yet. */
        val defaultTarget: Target
            get() = when (this) {
                ROUNDS -> Target.Finite(108)
                MINUTES -> Target.Finite(15)
            }
    }

    /** How many rounds or minutes, or the loop played until stopped. */
    sealed interface Target {
        val count: Int?

        data class Finite(override val count: Int) : Target

        data object Loop : Target {
            override val count: Int? get() = null
        }

        /** As the counts show it: "108", or "∞" for the loop. */
        val text: String
            get() = when (this) {
                is Finite -> "$count"
                Loop -> "∞"
            }
    }

    /** What a finite target comes to in the recording: its rounds, when the session ends and when its fade begins. */
    data class Limit(val count: Int, val endTime: Double, val fadeAt: Double)

    /** The measure picked, or the only one Settings offers. */
    val measure: Measure
        get() = when (lengthOptions) {
            ChantPreferences.LengthOptions.ROUNDS_OR_MINUTES -> pickedMeasure
            ChantPreferences.LengthOptions.ROUNDS -> Measure.ROUNDS
            ChantPreferences.LengthOptions.MINUTES -> Measure.MINUTES
        }

    /** The plan with `measure` picked (iOS sets `measure`). */
    fun withMeasure(measure: Measure): SessionPlan = copy(pickedMeasure = measure)

    /** The chant's target in the current measure: as chosen, or the measure's default. */
    val target: Target
        get() {
            val saved = chosenCounts[targetKey] ?: return measure.defaultTarget
            if (saved == 0) return Target.Loop
            return if (saved in measure.range) Target.Finite(saved) else measure.defaultTarget
        }

    /** The plan with `target` chosen for the chant in the current measure (iOS sets `target`). */
    fun withTarget(target: Target): SessionPlan = copy(chosenCounts = chosenCounts + (targetKey to (target.count ?: 0)))

    private val targetKey: String get() = targetKey(chant, measure)

    private val counts: List<Int> get() = lists[measure].orEmpty()

    private fun withCounts(counts: List<Int>): SessionPlan = copy(lists = lists + (measure to counts))

    /**
     * The counts offered for the current measure, in order, then the loop. The chant's target is among them even if it
     * has been taken off the list since (while it was the other chant's choice, say).
     */
    val choices: List<Target>
        get() {
            val count = target.count
            val counts = if (count != null && count !in counts) (counts + count).sorted() else counts
            return counts.map(Target::Finite) + Target.Loop
        }

    /** The plan offering `count` among the current measure's counts, in its place, and choosing it. */
    fun addChoice(count: Int): SessionPlan {
        if (count !in measure.range) return this
        val added = if (count in counts) this else withCounts((counts + count).sorted())
        return added.withTarget(Target.Finite(count))
    }

    /** The plan with `to` in place of `old` among the current measure's counts, in its order, and chosen. */
    fun changeChoice(old: Int, to: Int): SessionPlan {
        if (to !in measure.range) return this
        val changed = counts.filter { it != old }
        return withCounts(if (to in changed) changed else (changed + to).sorted()).withTarget(Target.Finite(to))
    }

    /** Whether the chosen count can be taken off the list: a count (not the loop), with another left after it. */
    val canRemoveChoice: Boolean
        get() {
            val count = target.count ?: return false
            return counts.any { it != count }
        }

    /**
     * The plan with the chosen count taken off the list, choosing the one that takes its place: the next larger, else
     * the next smaller.
     */
    fun removeChoice(): SessionPlan {
        val count = target.count
        if (!canRemoveChoice || count == null) return this
        val remaining = counts.filter { it != count }
        val next = remaining.firstOrNull { it > count } ?: remaining.last()
        return withCounts(remaining).withTarget(Target.Finite(next))
    }

    /**
     * What `target` would come to in the chant's `timeline`, in the current measure: its rounds, length and fade (null
     * for the loop, and for a count out of the measure's range).
     */
    fun limit(target: Target, timeline: ChantTimeline): Limit? {
        val value = (target as? Target.Finite)?.count ?: return null
        if (value !in measure.range) return null
        val count = when (measure) {
            Measure.ROUNDS -> timeline.clamp(value)
            Measure.MINUTES -> timeline.count(forSeconds = value * 60.0)
        }
        return Limit(count, endTime = timeline.duration(count = count), fadeAt = timeline.fadeStart(count))
    }

    companion object {
        /** Where `chosenCounts` keeps a chant's count in a measure: "aumNamahShivaya.rounds", as iOS keys it. */
        fun targetKey(chant: Chant, measure: Measure): String = "${chant.key}.${measure.word}"
    }
}
