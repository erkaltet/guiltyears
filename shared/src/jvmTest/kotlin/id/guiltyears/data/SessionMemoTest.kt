package id.guiltyears.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SessionMemoTest {

    @Test
    fun aSecondCallerIsServedTheKeptAnswer() = runBlocking {
        val fetches = AtomicInteger()
        val memo = SessionMemo<String, Int>(maxEntries = 4)
        repeat(3) {
            assertEquals(7, memo.getOrFetch("k") { Result.success(fetches.incrementAndGet() + 6) }.getOrThrow())
        }
        assertEquals(1, fetches.get())
    }

    @Test
    fun concurrentCallersShareOneFetch() = runBlocking {
        val fetches = AtomicInteger()
        val memo = SessionMemo<String, Int>(maxEntries = 4)
        val answers = (1..8).map {
            async {
                memo.getOrFetch("k") {
                    fetches.incrementAndGet()
                    delay(50)
                    Result.success(7)
                }.getOrThrow()
            }
        }.awaitAll()
        assertEquals(List(8) { 7 }, answers)
        assertEquals(1, fetches.get())
    }

    @Test
    fun differentKeysNeverShareAnAnswer() = runBlocking {
        // The repository keys on identity + Incognito; this is the property
        // that keeps an authenticated answer out of an Incognito session.
        val memo = SessionMemo<Pair<String, Boolean>, String>(maxEntries = 4)
        val signedIn = memo.getOrFetch("account" to false) { Result.success("personal") }.getOrThrow()
        val incognito = memo.getOrFetch("account" to true) { Result.success("anonymous") }.getOrThrow()
        assertEquals("personal", signedIn)
        assertEquals("anonymous", incognito)
        assertEquals(
            "personal",
            memo.getOrFetch("account" to false) { error("must not fetch") }.getOrThrow(),
        )
    }

    @Test
    fun theLeastRecentlyUsedAnswerIsEvicted() = runBlocking {
        val memo = SessionMemo<String, String>(maxEntries = 2)
        suspend fun ask(key: String) = memo.getOrFetch(key) { Result.success(key.uppercase()) }.getOrThrow()
        ask("a"); ask("b"); ask("a") // a is fresh again; b is now eldest
        ask("c") // evicts b, not a
        assertEquals("A", memo.getOrFetch("a") { error("must not fetch") }.getOrThrow())
        var refetched = false
        memo.getOrFetch("b") { refetched = true; Result.success("B") }
        assertTrue(refetched)
    }

    @Test
    fun anAnswerOlderThanTheTtlIsFetchedAgain() = runBlocking {
        var now = 0L
        val fetches = AtomicInteger()
        val memo = SessionMemo<String, Int>(maxEntries = 4, ttlMs = 1_000) { now }
        assertEquals(1, memo.getOrFetch("k") { Result.success(fetches.incrementAndGet()) }.getOrThrow())
        now = 999
        assertEquals(1, memo.getOrFetch("k") { Result.success(fetches.incrementAndGet()) }.getOrThrow())
        now = 1_000
        assertEquals(2, memo.getOrFetch("k") { Result.success(fetches.incrementAndGet()) }.getOrThrow())
    }

    @Test
    fun aFailureIsNotKept() = runBlocking {
        val fetches = AtomicInteger()
        val memo = SessionMemo<String, Int>(maxEntries = 4)
        val first = memo.getOrFetch("k") {
            if (fetches.incrementAndGet() == 1) Result.failure(IllegalStateException("down"))
            else Result.success(7)
        }
        assertTrue(first.isFailure)
        assertEquals(7, memo.getOrFetch("k") { Result.success(7) }.getOrThrow())
    }

    @Test
    fun aDeclinedAnswerIsNotKept() = runBlocking {
        val fetches = AtomicInteger()
        val memo = SessionMemo<String, List<Int>>(maxEntries = 4)
        repeat(2) {
            memo.getOrFetch("k", shouldCache = { it.isNotEmpty() }) {
                fetches.incrementAndGet()
                Result.success(emptyList())
            }
        }
        assertEquals(2, fetches.get())
    }

    @Test
    fun invalidationForgetsEverything() = runBlocking {
        val memo = SessionMemo<String, Int>(maxEntries = 4)
        memo.getOrFetch("k") { Result.success(1) }
        memo.invalidateAll()
        assertEquals(2, memo.getOrFetch("k") { Result.success(2) }.getOrThrow())
    }
}
