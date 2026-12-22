package com.vibevault.app.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deduplicates concurrent identical requests: while a request for [K] is in flight,
 * every other caller with the same key awaits the same result instead of firing a
 * duplicate network call (rapid taps, parallel Home/Search mounts, recomposition).
 *
 * The leader runs [block] in its own coroutine; if the leader is cancelled, waiters
 * transparently retry as the new leader rather than inheriting the cancellation.
 */
class InFlightRequestCoalescer<K : Any, V> {

    private val inFlight = ConcurrentHashMap<K, CompletableDeferred<V>>()

    /** Number of keys currently executing (useful for tests and diagnostics). */
    val activeCount: Int get() = inFlight.size

    private val waiting = AtomicInteger()

    /** Number of callers currently parked waiting for an in-flight leader (diagnostics and deterministic tests). */
    val waiterCount: Int get() = waiting.get()

    suspend fun run(key: K, block: suspend () -> V): V {
        while (true) {
            val mine = CompletableDeferred<V>()
            val existing = inFlight.putIfAbsent(key, mine)
            if (existing == null) {
                try {
                    val value = block()
                    mine.complete(value)
                    return value
                } catch (t: Throwable) {
                    mine.completeExceptionally(t)
                    throw t
                } finally {
                    inFlight.remove(key, mine)
                }
            }
            waiting.incrementAndGet()
            try {
                return existing.await()
            } catch (e: CancellationException) {
                // Either this waiter was cancelled (rethrows) or the leader was (loop and retry).
                currentCoroutineContext().ensureActive()
            } finally {
                waiting.decrementAndGet()
            }
        }
    }
}
