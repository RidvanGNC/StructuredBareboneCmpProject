package org.structured_barebone.data.client

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// advanceTimeBy and testScheduler are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class SessionCleanerTest {
    @Test
    fun steps_run_in_order_while_the_tokens_still_exist_and_the_tokens_are_cleared_last() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        val seen = mutableListOf<String>()
        val cleaner = SessionCleaner(
            tokens,
            listOf(
                SignOutStep { seen += "first:${tokens.accessToken()}" },
                SignOutStep { seen += "second:${tokens.accessToken()}" },
            ),
        )

        cleaner.signOut()

        assertEquals(listOf("first:access", "second:access"), seen)
        assertNull(tokens.accessToken())
        assertFalse(tokens.isLoggedIn)
    }

    @Test
    fun a_failing_step_does_not_stop_the_others() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        var secondRan = false
        val cleaner = SessionCleaner(
            tokens,
            listOf(SignOutStep { error("offline") }, SignOutStep { secondRan = true }),
        )

        cleaner.signOut()

        assertEquals(true, secondRan)
        assertFalse(tokens.isLoggedIn)
    }

    @Test
    fun a_hanging_step_is_skipped_after_its_timeout() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        var afterHang = false
        val cleaner = SessionCleaner(
            tokens,
            listOf(SignOutStep { delay(60_000) }, SignOutStep { afterHang = true }),
            stepTimeoutMillis = 1_000,
        )

        cleaner.signOut()

        assertEquals(true, afterHang)
        assertFalse(tokens.isLoggedIn)
        assertEquals(1_000L, testScheduler.currentTime)
    }

    @Test
    fun cancelling_the_sign_out_still_clears_the_tokens() = runTest {
        val inner = InMemoryTokenProvider("access", "refresh")
        // A real store suspends while it clears; a cancelled caller must not interrupt that.
        val tokens = object : TokenProvider by inner {
            override suspend fun clear(sessionId: Long?) {
                delay(10)
                inner.clear(sessionId)
            }
        }
        val cleaner = SessionCleaner(tokens, listOf(SignOutStep { delay(60_000) }), stepTimeoutMillis = 120_000)

        val job = launch { cleaner.signOut() }
        advanceTimeBy(1_000)
        job.cancel(CancellationException("screen closed"))
        job.join()

        assertFalse(tokens.isLoggedIn)
        assertNull(tokens.refreshToken())
    }

    @Test
    fun an_app_closed_while_the_steps_run_starts_signed_out() = runTest {
        val settings = MapSettings()
        val keys = InMemorySecureKeyStore()
        val tokens = TokenStorage(settings, keys)
        tokens.save("access", "refresh")

        val signOut = launch { SessionCleaner(tokens, listOf(SignOutStep { awaitCancellation() })).signOut() }
        runCurrent()

        // The session goes on in this process, because the steps need it; also when the server renews it meanwhile.
        assertEquals("refresh", tokens.refreshToken())
        assertTrue(tokens.renew(SessionTokens(1, "access-2", "refresh-2")))
        assertEquals("refresh-2", tokens.refreshToken())

        val restarted = TokenStorage(settings, keys)
        assertFalse(restarted.isLoggedIn, "the user is signed in again after a restart")
        assertNull(restarted.tokens())
        assertEquals(2, restarted.nextSessionId, "the number of the ended session is never used again")
        signOut.cancelAndJoin()
    }

    @Test
    fun steps_run_in_their_declared_order() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        val seen = mutableListOf<Int>()
        fun step(position: Int) = object : SignOutStep {
            override val order = position
            override suspend fun run() {
                seen += position
            }
        }

        SessionCleaner(tokens, listOf(step(Int.MAX_VALUE), step(10), step(-5))).signOut()

        assertEquals(listOf(-5, 10, Int.MAX_VALUE), seen)
    }

    @Test
    fun steps_are_server_calls_so_none_runs_without_a_valid_session() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        val seen = mutableListOf<String>()
        val cleaner = SessionCleaner(
            tokens,
            // The server rejects the refresh token during the first step.
            listOf(SignOutStep { seen += "first"; tokens.clear() }, SignOutStep { seen += "second" }),
        )

        cleaner.signOut()
        cleaner.signOut()

        assertEquals(listOf("first"), seen)
    }

    @Test
    fun a_slow_sign_out_does_not_end_the_session_of_the_next_user() = runTest {
        val tokens = InMemoryTokenProvider("access-a", "refresh-a")
        val cleaner = SessionCleaner(tokens, listOf(SignOutStep { tokens.save("access-b", "refresh-b") }))

        cleaner.signOut()

        assertEquals("access-b", tokens.accessToken())
    }

    @Test
    fun without_steps_it_only_clears_the_tokens() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")

        SessionCleaner(tokens).signOut()

        assertFalse(tokens.isLoggedIn)
    }
}
