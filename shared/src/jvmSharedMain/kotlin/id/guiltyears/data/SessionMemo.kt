package id.guiltyears.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.util.concurrent.ConcurrentHashMap

/**
 * A bounded, optionally expiring memo for one session's answers, with
 * in-flight sharing: two callers asking for the same key at the same time
 * wait on one fetch instead of paying for two.
 *
 * The key is the caller's to scope — [YtMusicRepository] keys on the
 * signed-in identity plus Incognito, so an answer fetched as one listener
 * (or anonymously, under Incognito) is never served to another. That
 * scoping is the whole safety story here; this class only bounds size,
 * age, and duplication.
 *
 * Only successes are kept. A failure is shared by whoever was already
 * waiting on that fetch — the same answer their own fetch failing would
 * have given them — and then forgotten, so the next caller retries rather
 * than being served a remembered outage. [shouldCache] can decline a
 * success too, for answers whose empty form means "the fetch quietly
 * failed" rather than "there is nothing".
 *
 * A fetch runs in this memo's own scope, not the caller's: a caller that
 * stops caring (the typeahead pipeline, cancelled by the next keystroke)
 * must not take the fetch down for the other pipeline still waiting on
 * it, and a completed answer is worth keeping for the caller arriving a
 * debounce later.
 */
internal class SessionMemo<K, V>(
    private val maxEntries: Int,
    private val ttlMs: Long? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Entry<V>(val value: V, val at: Long)

    // Access-ordered, so eviction drops the answer nobody has asked for
    // longest. Every touch is synchronized: gets mutate the order.
    private val entries = LinkedHashMap<K, Entry<V>>(0, 0.75f, true)
    private val inFlight = ConcurrentHashMap<K, Deferred<Result<V>>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun getOrFetch(
        key: K,
        shouldCache: (V) -> Boolean = { true },
        fetch: suspend () -> Result<V>,
    ): Result<V> {
        synchronized(entries) {
            val entry = entries[key]
            if (entry != null) {
                if (ttlMs == null || clock() - entry.at < ttlMs) return Result.success(entry.value)
                entries.remove(key)
            }
        }
        val deferred = inFlight.computeIfAbsent(key) {
            scope.async {
                fetch().also { result ->
                    result.getOrNull()?.takeIf(shouldCache)?.let { value ->
                        synchronized(entries) {
                            entries[key] = Entry(value, clock())
                            while (entries.size > maxEntries) {
                                entries.remove(entries.keys.first())
                            }
                        }
                    }
                }
            }
        }
        // Registered after insertion, so a fetch that finished before it
        // was even in the map still clears its own slot; removing by value
        // keeps a newer fetch for the same key from being evicted by an
        // older one's completion.
        deferred.invokeOnCompletion { inFlight.remove(key, deferred) }
        return deferred.await()
    }

    /** Forget everything, for a write that makes the kept answers stale. */
    fun invalidateAll() {
        synchronized(entries) { entries.clear() }
    }
}
