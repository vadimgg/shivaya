package app.chant.aumnamahshivaya.graphics

import android.util.Log

/**
 * Something made once on the sky's GL thread, the first time it is asked for (with the context current): kept once
 * made, and not tried again if it couldn't be.
 */
internal class GlOnce<T : Any> {
    private sealed interface State<out T> {
        data object NotYet : State<Nothing>
        data object Preparing : State<Nothing>
        class Ready<T>(val value: T) : State<T>
        data object Failed : State<Nothing>

    }

    private var state: State<T> = State.NotYet

    /** It, if it has been made. */
    val ready: T? get() = (state as? State.Ready)?.value

    /** What a frame drawn with it comes to while it isn't there: waiting while it is made, failed if it couldn't be. */
    val missing: SkyView.Drawn get() = if (state == State.Failed) SkyView.Drawn.FAILED else SkyView.Drawn.WAITING

    /** It, made with `make` the first time (on the GL thread); null if it couldn't be. */
    fun get(make: () -> T?): T? {
        when (val s = state) {
            is State.Ready -> return s.value
            State.Failed, State.Preparing -> return null
            State.NotYet -> Unit
        }
        val made = make()
        state = made?.let { State.Ready(it) } ?: State.Failed
        return made
    }

    /**
     * It, if it has been made (on the GL thread). The first time it is asked for, its work that needs no GL (`prepare`:
     * decoding, drawing) starts on a worker thread and null is returned; then `make` (uploading, building programs)
     * runs on the GL thread with what was prepared, so the GL thread draws the other skies meanwhile. Null until then,
     * and for good if either couldn't (anything thrown is logged). Once made, the log says how long it took (`name`
     * ready in n ms, n ms of them on the GL thread).
     */
    fun <P : Any> load(name: String, prepare: () -> P?, make: (P) -> T?): T? {
        when (val s = state) {
            is State.Ready -> return s.value
            State.Failed, State.Preparing -> return null
            State.NotYet -> Unit
        }
        state = State.Preparing
        val started = System.nanoTime()
        SkyContext.work {
            val prepared = attempt(name) { prepare() }
            SkyContext.run {
                val uploading = System.nanoTime()
                val made = prepared?.let { attempt(name) { if (SkyContext.prepare()) make(it) else null } }
                if (made != null) {
                    Log.i(SKY_LOG, "$name ready in ${(System.nanoTime() - started) / 1_000_000} ms " +
                        "(${(System.nanoTime() - uploading) / 1_000_000} ms on the GL thread)")
                }
                state = made?.let { State.Ready(it) } ?: State.Failed
            }
        }
        return null
    }

    private inline fun <R> attempt(name: String, work: () -> R?): R? = try {
        work()
    } catch (error: Throwable) {
        Log.e(SKY_LOG, "$name couldn't be made: its sky stays black", error)
        null
    }
}
