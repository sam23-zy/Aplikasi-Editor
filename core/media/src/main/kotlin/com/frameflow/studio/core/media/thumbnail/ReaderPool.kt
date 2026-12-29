package com.frameflow.studio.core.media.thumbnail

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps up to [capacity] readers open, one per key, so that reading many frames of one clip opens
 * it once rather than once a frame.
 *
 * - Uses of one key run one at a time: a reader is never read from two threads at once.
 * - A key past [capacity] closes the least recently used reader: at once if it is idle, otherwise
 *   as soon as the uses already waiting for it are over.
 * - A reader unused for [idleMillis] is closed, in [scope].
 * - A [use] whose read throws closes that reader and forgets it, so the next use opens a fresh one.
 *   A use cancelled while it reads keeps the reader: being cancelled says nothing about it.
 * - An [open] that throws leaves nothing behind.
 */
class ReaderPool<K : Any, R : Any>(
    private val scope: CoroutineScope,
    private val open: (K) -> R,
    private val close: (R) -> Unit,
    private val capacity: Int = 3,
    private val idleMillis: Long = 10_000,
) {
    private class Entry<R : Any> {
        val mutex = Mutex()

        /** Written by the use holding [mutex]; read under the pool's lock only when [users] is 0. */
        var reader: R? = null

        /** Uses running or waiting for [mutex]. */
        var users = 0

        /** Taken out of the pool to keep it at its capacity: closed when its last use is over. */
        var evicted = false

        var idleClose: Job? = null
    }

    private val lock = Any()

    /** In access order, least recently used first. */
    private val entries = LinkedHashMap<K, Entry<R>>(capacity + 1, LOAD_FACTOR, true)

    init {
        require(capacity >= 1) { "A pool keeps at least one reader" }
        require(idleMillis >= 0) { "An idle time cannot be negative" }
    }

    /** Runs [read] with the reader for [key], opening it if it is not open yet. */
    suspend fun <T> use(key: K, read: suspend (R) -> T): T {
        val (entry, evictedIdle) = synchronized(lock) {
            val entry = entries.getOrPut(key) { Entry() }
            entry.users++
            entry.idleClose?.cancel()
            entry.idleClose = null
            entry to evictPastCapacity()
        }
        evictedIdle.forEach(::closeQuietly)
        try {
            return entry.mutex.withLock {
                val reader = entry.reader ?: open(key).also { entry.reader = it }
                try {
                    read(reader)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    entry.reader = null
                    closeQuietly(reader)
                    throw failure
                }
            }
        } finally {
            finished(key, entry)?.let(::closeQuietly)
        }
    }

    /** Takes the least recently used entries out until the pool fits; returns the idle ones' readers. */
    private fun evictPastCapacity(): List<R> {
        val idle = mutableListOf<R>()
        val eldest = entries.entries.iterator()
        while (entries.size > capacity) {
            val entry = eldest.next().value
            eldest.remove()
            entry.evicted = true
            entry.idleClose?.cancel()
            entry.idleClose = null
            if (entry.users == 0) entry.reader?.let { reader -> idle += reader }.also { entry.reader = null }
        }
        return idle
    }

    /** Ends one use of [entry]; returns its reader if that reader is now to be closed. */
    private fun finished(key: K, entry: Entry<R>): R? = synchronized(lock) {
        entry.users--
        if (entry.users > 0) return null
        val reader = entry.reader
        when {
            entry.evicted -> reader.also { entry.reader = null }
            reader == null -> {
                if (entries[key] === entry) entries.remove(key)
                null
            }
            else -> {
                entry.idleClose = scope.launch {
                    delay(idleMillis)
                    closeIfStillIdle(key, entry)
                }
                null
            }
        }
    }

    private fun closeIfStillIdle(key: K, entry: Entry<R>) {
        val reader = synchronized(lock) {
            if (entry.users > 0 || entry.evicted || entries[key] !== entry) return
            entries.remove(key)
            entry.idleClose = null
            entry.reader.also { entry.reader = null }
        }
        reader?.let(::closeQuietly)
    }

    private fun closeQuietly(reader: R) {
        try {
            close(reader)
        } catch (_: Exception) {
            // Being thrown away: a reader that fails to close has nothing more to give.
        }
    }

    private companion object {
        const val LOAD_FACTOR = 0.75f
    }
}
