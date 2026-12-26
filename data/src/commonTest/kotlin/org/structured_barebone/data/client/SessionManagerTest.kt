package org.structured_barebone.data.client

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.Result
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerTest {
    private val events = mutableListOf<String>()
    private val messages = AppMessages()
    private val managers = mutableListOf<SessionManager>()

    private var onSignedIn: suspend () -> Unit = {}
    private var onSessionEnded: suspend () -> Unit = {}
    private val hooks = object : SessionHooks {
        override suspend fun startup() {
            events += "startup"
        }

        override suspend fun signedIn() {
            events += "signed-in"
            onSignedIn()
        }

        override suspend fun sessionEnded() {
            events += "ended"
            onSessionEnded()
        }
    }

    private val auth = object : AuthRepository {
        override suspend fun login(email: String, password: String): Result<Unit> = Result.Success(Unit)
        override suspend fun profile(): Result<UserProfile> = Result.Success(UserProfile("u1", "user@example.test"))
    }

    private fun TestScope.manager(tokens: TokenProvider, vararg steps: SignOutStep, config: AppConfig = AppConfig("https://api.test")) =
        SessionManager(
            config, tokens, auth, SessionCleaner(tokens, steps.toList()), hooks, messages,
            CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)),
        ).also { managers += it }

    @AfterTest
    fun tearDown() = managers.forEach { it.close() }

    @Test
    fun hooks_run_once_however_often_the_shell_starts() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        val manager = manager(tokens)

        repeat(3) { manager.start() }

        assertEquals(listOf("startup", "signed-in"), events)
    }

    @Test
    fun without_a_backend_the_app_counts_as_signed_in_once() = runTest {
        val manager = manager(InMemoryTokenProvider(), config = AppConfig())
        repeat(2) { manager.start() }

        assertEquals(SessionState.SIGNED_IN, manager.session.value.state)
        assertEquals(listOf("startup", "signed-in"), events)
    }

    @Test
    fun server_steps_run_only_for_a_sign_out_and_the_clean_up_for_every_end() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        val manager = manager(tokens, SignOutStep { events += "server:${tokens.accessToken()}" })
        manager.start()
        events.clear()

        manager.signOut()
        assertEquals(listOf("server:access", "ended"), events)
        assertNull(messages.current.value)

        tokens.save("access-2", "refresh-2")
        events.clear()
        tokens.clear()

        assertEquals(listOf("ended"), events)
        assertNotNull(messages.current.value)
    }

    @Test
    fun a_message_of_one_user_is_gone_when_the_session_ends() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        val manager = manager(tokens)
        manager.start()
        messages.post(AppMessage.success("notes.archived", "Title only this user may see"))

        manager.signOut()

        assertNull(messages.current.value)
    }

    @Test
    fun the_next_user_gets_in_only_after_the_clean_up_of_the_previous_one() = runTest {
        val cleanUp = CompletableDeferred<Unit>()
        onSessionEnded = { cleanUp.await() }
        val tokens = InMemoryTokenProvider("access-a", "refresh-a")
        val manager = manager(tokens)
        manager.start()
        val scopeOfA = manager.session.value.scopeId
        events.clear()

        tokens.clear()
        tokens.save("access-b", "refresh-b")
        assertEquals(SessionState.CHECKING, manager.session.value.state)

        cleanUp.complete(Unit)

        assertEquals(SessionState.SIGNED_IN, manager.session.value.state)
        assertNotEquals(scopeOfA, manager.session.value.scopeId)
        assertEquals(listOf("ended", "signed-in"), events)
    }

    @Test
    fun work_of_a_signed_in_hook_stops_before_the_clean_up() = runTest {
        onSignedIn = {
            try {
                awaitCancellation()
            } finally {
                events += "stopped"
            }
        }
        val tokens = InMemoryTokenProvider("access", "refresh")
        manager(tokens).start()
        events.clear()

        tokens.clear()

        assertEquals(listOf("stopped", "ended"), events)
    }

    @Test
    fun a_refresh_keeps_the_scope_of_the_open_screens() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        val manager = manager(tokens)
        manager.start()
        val before = manager.session.value

        tokens.renew(SessionTokens(assertNotNull(tokens.sessionId.value), "access-2", "refresh-2"))

        assertEquals(before, manager.session.value)
        assertEquals(listOf("startup", "signed-in"), events)
    }
}
