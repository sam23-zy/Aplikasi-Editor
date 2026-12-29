package com.frameflow.studio.core.media.thumbnail

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderPoolTest {

    /** A reader that knows its key and which opening of that key it is. */
    private data class Reader(val key: String, val opening: Int)

    private class Calls {
        val opened = mutableListOf<String>()
        val closed = mutableListOf<Reader>()
        var failNextOpen = false

        fun open(key: String): Reader {
            if (failNextOpen) {
                failNextOpen = false
                throw IllegalStateException("cannot open $key")
            }
            opened += key
            return Reader(key, opened.count { it == key })
        }
    }

    private fun TestScope.pool(calls: Calls, scope: CoroutineScope = backgroundScope) =
        ReaderPool(scope, open = calls::open, close = { reader: Reader -> calls.closed += reader })

    @Test
    fun sameKeyReusesOneReader() = runTest {
        val calls = Calls()
        val pool = pool(calls)

        pool.use("a") { }
        pool.use("a") { }

        assertEquals(listOf("a"), calls.opened)
        assertTrue(calls.closed.isEmpty())
    }

    @Test
    fun fourthKeyClosesTheLeastRecentlyUsed() = runTest {
        val calls = Calls()
        val pool = pool(calls)

        for (key in listOf("a", "b", "c", "a", "d")) pool.use(key) { }

        assertEquals(listOf(Reader("b", 1)), calls.closed)
    }

    @Test
    fun readerIdleForTenSecondsIsClosed() = runTest {
        val calls = Calls()
        val pool = pool(calls)

        pool.use("a") { }
        advanceTimeBy(9_999)
        assertTrue(calls.closed.isEmpty())
        advanceTimeBy(2)

        assertEquals(listOf(Reader("a", 1)), calls.closed)
    }

    @Test
    fun usesOfOneKeyRunOneAtATime() = runTest {
        val calls = Calls()
        val pool = pool(calls)
        val gates = List(2) { CompletableDeferred<Unit>() }
        var inUse = 0
        var most = 0

        val uses = gates.map { gate ->
            async {
                pool.use("a") {
                    inUse++
                    most = maxOf(most, inUse)
                    gate.await()
                    inUse--
                }
            }
        }
        runCurrent()
        gates.forEach { it.complete(Unit) }
        uses.forEach { it.await() }

        assertEquals(1, most)
        assertEquals(listOf("a"), calls.opened)
    }

    @Test
    fun evictedReaderInUseClosesAfterItsUse() = runTest {
        val calls = Calls()
        val pool = pool(calls)
        val gate = CompletableDeferred<Unit>()

        val reading = launch { pool.use("a") { gate.await() } }
        runCurrent()
        for (key in listOf("b", "c", "d")) pool.use(key) { }
        assertTrue("a is still being read", calls.closed.none { it.key == "a" })

        gate.complete(Unit)
        reading.join()

        assertEquals(listOf(Reader("a", 1)), calls.closed)
    }

    @Test
    fun readerThatFailsIsClosedAndOpenedAgain() = runTest {
        val calls = Calls()
        val pool = pool(calls)

        val failure = runCatching { pool.use<Unit>("a") { throw IllegalArgumentException("bad frame") } }.exceptionOrNull()
        pool.use("a") { }

        assertTrue(failure is IllegalArgumentException)
        assertEquals(listOf("a", "a"), calls.opened)
        assertEquals(listOf(Reader("a", 1)), calls.closed)
    }

    @Test
    fun cancelledUseKeepsItsReader() = runTest {
        val calls = Calls()
        val pool = pool(calls)

        val reading = launch { pool.use("a") { CompletableDeferred<Unit>().await() } }
        runCurrent()
        reading.cancel()
        reading.join()
        pool.use("a") { }

        assertEquals(listOf("a"), calls.opened)
        assertTrue(calls.closed.isEmpty())
    }

    @Test
    fun failedOpenCachesNothing() = runTest {
        val calls = Calls().apply { failNextOpen = true }
        val pool = pool(calls)

        val failure = runCatching { pool.use("a") { } }.exceptionOrNull()
        val reader = pool.use("a") { it }

        assertTrue(failure is IllegalStateException)
        assertEquals(Reader("a", 1), reader)
    }
}
