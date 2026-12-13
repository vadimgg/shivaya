package app.chant.aumnamahshivaya.graphics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** StormAtlasStore's bookkeeping: one load for every holder, let go with the last, and failures holding nothing. */
class SharedLoadTest {
    private class Thing

    private val released = mutableListOf<Thing>()
    private val failures = mutableListOf<Throwable>()

    private fun runStore(body: suspend kotlinx.coroutines.CoroutineScope.(SharedLoad<Thing>) -> Unit) = runBlocking {
        body(SharedLoad(this, release = { released += it }, failed = { failures += it }))
    }

    @Test
    fun aLoadThatThrowsGivesNullHoldsNothingAndLoadsAgainNextTime() = runStore { store ->
        assertNull(store.hold { throw OutOfMemoryError("Failed to allocate 53084160 bytes") })
        assertEquals(0, store.holders)
        assertEquals(1, failures.size)
        val thing = Thing()
        assertSame(thing, store.hold { thing })
        assertEquals(1, store.holders)
        store.letGo()
        assertEquals(listOf(thing), released)
    }

    @Test
    fun aLoadThatGivesNothingHoldsNothing() = runStore { store ->
        assertNull(store.hold { null })
        assertEquals(0, store.holders)
        assertEquals(0, failures.size)
    }

    @Test
    fun holdersWaitingForAFailedLoadAllGetNull() = runStore { store ->
        val gate = CompletableDeferred<Unit>()
        val first = async { store.hold { gate.await(); error("broken PNG") } }
        val second = async { store.hold { error("loaded twice") } }
        yield()
        assertEquals(2, store.holders)
        gate.complete(Unit)
        assertNull(first.await())
        assertNull(second.await())
        assertEquals(0, store.holders)
        assertEquals(1, failures.size)
    }

    @Test
    fun oneLoadForEveryHolderLetGoWithTheLast() = runStore { store ->
        val thing = Thing()
        var loads = 0
        assertSame(thing, store.hold { loads += 1; thing })
        assertSame(thing, store.hold { loads += 1; Thing() })
        assertEquals(1, loads)
        store.letGo()
        assertEquals(emptyList<Thing>(), released)
        store.letGo()
        assertEquals(listOf(thing), released)
    }

    @Test
    fun theLastHolderGoingWhileItLoadsCancelsTheLoadAndTheNextLoadsAfresh() = runStore { store ->
        val gate = CompletableDeferred<Unit>()
        var cancelled = false
        val waiting = async {
            store.hold {
                try {
                    gate.await()
                } catch (e: CancellationException) {
                    cancelled = true
                    throw e
                }
                Thing()
            }
        }
        yield()
        waiting.cancel()
        repeat(3) { yield() }
        assertEquals(0, store.holders)
        assertTrue(cancelled)
        gate.complete(Unit)
        repeat(3) { yield() }
        assertEquals(emptyList<Thing>(), released)
        val thing = Thing()
        assertSame(thing, store.hold { thing })
        assertEquals(1, store.holders)
    }}
