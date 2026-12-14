package app.chant.aumnamahshivaya.debug

import android.os.Handler
import app.chant.aumnamahshivaya.session.ChantSession

/**
 * Debug: begins, jumps or closes as the launch asks (ChantSession.debugAutostart); once the run plays, pauses 1.5 s
 * after, if it asks. The service calls it once the timings are loaded, on the `handler`'s thread.
 */
internal fun applyDebugAutostart(launch: DebugLaunch, session: ChantSession, handler: Handler) {
    session.debugAutostart(launch.closing, launch.freeze, launch.autostart, launch.has(DebugLaunch.Flag.MUTE))
    val run = (session.phase.value as? ChantSession.Phase.Live)?.run ?: return
    if (launch.has(DebugLaunch.Flag.PAUSED)) whenPlaying(session, handler, run.id, 1_500) { session.pause(run.id) }
}

/** Debug: `action`, `delay` ms after run `runId` begins to play (it waits while the run starts). */
private fun whenPlaying(session: ChantSession, handler: Handler, runId: Long, delay: Long, action: () -> Unit) {
    val phase = session.phase.value as? ChantSession.Phase.Live ?: return
    if (phase.run.id != runId) return
    when (phase) {
        is ChantSession.Phase.Starting ->
            handler.postDelayed({ whenPlaying(session, handler, runId, delay, action) }, 100)
        is ChantSession.Phase.Playing -> handler.postDelayed(action, delay)
        is ChantSession.Phase.Paused, is ChantSession.Phase.Stopping -> Unit
    }
}
