package org.structured_barebone.data.client

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.model.GuestSetting
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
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

    private var onGuestSetting: suspend () -> Result<GuestSetting> = { Result.Success(GuestSetting(enabled = true)) }
    private val optional = AppConfig("https://api.test", accountMode = AccountMode.OPTIONAL, sessionCheckWaitMillis = 2_000)

    private var onProfile: suspend () -> Unit = {}
    private val auth = object : AuthRepository {
        override suspend fun login(email: String, password: String): Result<Unit> = Result.Success(Unit)
        override suspend fun profile(): Result<UserProfile> {
            onProfile()
            return Result.Success(UserProfile("u1", "user@example.test"))
        }
    }

    private fun TestScope.manager(tokens: TokenProvider, vararg steps: SignOutStep, config: AppConfig = AppConfig("https://api.test")): SessionManager {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val user = CurrentUser(auth, tokens, scope)
        val guests = GuestAccess(config, { onGuestSetting() }, user)
        return SessionManager(config, tokens, user, SessionCleaner(tokens, steps.toList()), hooks, messages, scope, guests).also { managers += it }
    }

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
    fun with_optional_accounts_the_app_is_open_to_guests_but_not_before_the_clean_up() = runTest {
        val cleanUp = CompletableDeferred<Unit>()
        onSessionEnded = { cleanUp.await() }
        val tokens = InMemoryTokenProvider()
        val manager = manager(tokens, config = optional)
        assertEquals(SessionState.CHECKING, manager.session.value.state)

        manager.start()
        assertEquals(SessionState.GUEST, manager.session.value.state)
        assertEquals(listOf("startup"), events, "a guest is nobody who signed in")
        val guestScope = manager.session.value.scopeId

        tokens.save("access", "refresh")
        assertEquals(SessionState.SIGNED_IN, manager.session.value.state)
        assertEquals(guestScope, manager.session.value.scopeId, "the guest keeps the open pages")

        manager.signOut()
        assertEquals(SessionState.CHECKING, manager.session.value.state)
        assertNotEquals(guestScope, manager.session.value.scopeId, "the next guest does not")
        cleanUp.complete(Unit)
        assertEquals(SessionState.GUEST, manager.session.value.state)
        assertNotEquals(guestScope, manager.session.value.scopeId)
        assertNull(messages.current.value)
    }

    @Test
    fun a_guest_who_signs_in_is_never_shown_as_being_checked() = runTest {
        val tokens = InMemoryTokenProvider()
        val manager = manager(tokens, config = optional)
        manager.start()
        val seen = mutableListOf<Session>()
        val watching = CoroutineScope(UnconfinedTestDispatcher(testScheduler)).launch { manager.session.collect { seen += it } }

        tokens.save("access", "refresh")
        watching.cancel()

        assertEquals(listOf(Session(SessionState.GUEST, 1), Session(SessionState.SIGNED_IN, 1)), seen)
    }

    @Test
    fun the_guest_setting_is_loaded_at_the_start_and_after_every_session() = runTest {
        var loads = 0
        onGuestSetting = {
            loads++
            Result.Success(GuestSetting(enabled = loads != 2))
        }
        val tokens = InMemoryTokenProvider()
        val manager = manager(tokens, config = optional)
        manager.start()
        assertEquals(SessionState.GUEST, manager.session.value.state)

        tokens.save("access", "refresh")
        assertEquals(1, loads)
        tokens.clear()

        // Switched off on the server meanwhile.
        assertEquals(Session(SessionState.SIGNED_OUT, null), manager.session.value)
        assertEquals(ErrorCodes.SESSION_EXPIRED, (messages.current.value?.content as? AppError)?.code)
        tokens.save("access", "refresh")
        tokens.clear()
        assertEquals(SessionState.GUEST, manager.session.value.state)
        assertEquals(3, loads)
    }

    @Test
    fun the_message_about_an_expired_session_goes_with_the_next_sign_in() = runTest {
        val tokens = InMemoryTokenProvider("access", "refresh")
        manager(tokens, config = optional).start()
        tokens.clear()
        assertEquals(ErrorCodes.SESSION_EXPIRED, (messages.current.value?.content as? AppError)?.code)

        tokens.save("access", "refresh")

        assertNull(messages.current.value)
    }

    @Test
    fun a_guest_setting_that_does_not_arrive_in_time_or_fails_counts_as_closed() = runTest {
        onGuestSetting = { awaitCancellation() }
        val manager = manager(InMemoryTokenProvider(), config = optional)
        manager.start()
        advanceTimeBy(1_999)
        assertEquals(SessionState.CHECKING, manager.session.value.state)
        advanceTimeBy(2)
        assertEquals(SessionState.SIGNED_OUT, manager.session.value.state)

        onGuestSetting = { Result.Error(AppError(ErrorKind.NETWORK_UNREACHABLE)) }
        val offline = manager(InMemoryTokenProvider(), config = optional)
        offline.start()
        assertEquals(SessionState.SIGNED_OUT, offline.session.value.state)
    }

    @Test
    fun a_stored_session_waits_for_the_guest_setting_no_longer_than_for_its_own_check() = runTest {
        onGuestSetting = { awaitCancellation() }
        val manager = manager(InMemoryTokenProvider("access", "refresh"), config = optional)
        manager.start()
        advanceTimeBy(1_999)
        assertEquals(SessionState.CHECKING, manager.session.value.state)
        advanceTimeBy(2)

        assertEquals(SessionState.SIGNED_IN, manager.session.value.state)
    }

    @Test
    fun a_server_that_does_not_answer_delays_the_start_by_the_configured_time_only() = runTest {
        onProfile = { awaitCancellation() }
        val tokens = InMemoryTokenProvider("access", "refresh")
        val manager = manager(tokens, config = AppConfig("https://api.test", sessionCheckWaitMillis = 2_000))
        manager.start()

        advanceTimeBy(1_999)
        assertEquals(SessionState.CHECKING, manager.session.value.state)
        assertEquals(listOf("startup"), events)
        advanceTimeBy(2)
        assertEquals(SessionState.SIGNED_IN, manager.session.value.state)
        assertEquals(listOf("startup", "signed-in"), events)
    }

    @Test
    fun a_session_refused_after_the_app_has_opened_ends_with_the_message() = runTest {
        val refused = CompletableDeferred<Unit>()
        val tokens = InMemoryTokenProvider("access", "refresh")
        onProfile = {
            refused.await()
            tokens.clear()
        }
        val manager = manager(tokens)
        manager.start()
        advanceTimeBy(3_001)
        assertEquals(SessionState.SIGNED_IN, manager.session.value.state)
        assertNull(messages.current.value)

        refused.complete(Unit)

        assertEquals(SessionState.SIGNED_OUT, manager.session.value.state)
        assertEquals(ErrorKind.UNAUTHORIZED, (messages.current.value?.content as? AppError)?.kind)
        assertEquals("ended", events.last())
    }

    @Test
    fun a_check_that_ends_in_time_opens_the_app_at_once() = runTest {
        onProfile = { delay(500) }
        val manager = manager(InMemoryTokenProvider("access", "refresh"))
        manager.start()

        advanceTimeBy(499)
        assertEquals(SessionState.CHECKING, manager.session.value.state)
        advanceTimeBy(2)
        assertEquals(SessionState.SIGNED_IN, manager.session.value.state)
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
