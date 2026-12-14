package app.chant.aumnamahshivaya.graphics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext

/**
 * Something loaded once while anyone holds it and let go when the last holder does (StormAtlasStore's bookkeeping): a
 * holder asking while it loads waits for the same load. A load that fails, by returning null or throwing anything at
 * all (said through `failed`), gives every waiting holder null and holds nothing, and the next to ask loads it again.
 * Used on one thread.
 */
internal class SharedLoad<T : Any>(
    private val scope: CoroutineScope,
    private val release: (T) -> Unit,
    private val failed: (Throwable) -> Unit,
) {
    private var held: T? = null
    private var loading: Deferred<T?>? = null

    /** How many hold it, or are waiting for it. */
    var holders = 0
        private set

    /** It, loaded with `load` if no one holds it, held until `letGo`; null if it couldn't be loaded. */
    suspend fun hold(load: suspend () -> T?): T? {
        holders += 1
        var kept = false
        try {
            held?.let {
                kept = true
                return it
            }
            // started only once it is `loading`, so a load ending at once (on an immediate dispatcher) finds itself there
            val loaded = (loading ?: scope.async(start = CoroutineStart.LAZY) { loadOnce(load) }.also { loading = it })
                .await()
            kept = loaded != null
            return loaded
        } finally {
            if (!kept) letGo()                    // failed, or the caller went while waiting
        }
    }

    /**
     * Lets go for one holder: with none left, it is released, or, still loading, its load is cancelled (Shiva's start
     * screen shown for a moment doesn't stream the whole atlas only to delete it) and the next holder loads it afresh.
     */
    fun letGo() {
        holders -= 1
        if (holders > 0) return
        loading?.let {
            loading = null
            it.cancel()
        }
        val value = held ?: return
        held = null
        release(value)
    }

    private suspend fun loadOnce(load: suspend () -> T?): T? {
        val job = currentCoroutineContext()[Job]
        val value = try {
            load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failed(error)
            null
        } finally {
            if (loading === job) loading = null                 // a cancelled load has already made way for the next
        }
        if (value != null) {
            // a load cancelled once it had finished, or every holder gone meanwhile: nobody is to hold it
            if (job?.isActive == false || holders == 0) release(value) else held = value
        }
        return value
    }
}
