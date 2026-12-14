package app.chant.aumnamahshivaya.ui.setup.counts

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.theme.formatMinutes

/**
 * What the plan (or `target`, in its measure) comes to in its own chant's recording: about how long, in rounds; about
 * how many rounds, in minutes; or that it plays until stopped.
 */
internal fun estimate(plan: SessionPlan, controls: ChantControls, target: Target = plan.target): String {
    if (target == Target.Loop) return "plays until you stop"
    val limit = controls.limit(plan, target) ?: return ""
    return when (plan.measure) {
        Measure.ROUNDS -> "≈ " + formatMinutes(limit.endTime)
        Measure.MINUTES ->
            "≈ ${limit.count} ${Chant.roundUnit(limit.count)}"
    }
}
