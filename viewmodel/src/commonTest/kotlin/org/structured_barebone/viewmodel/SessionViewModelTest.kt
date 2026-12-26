package org.structured_barebone.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.SessionCleaner
import org.structured_barebone.data.client.SessionHooks
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.SessionState
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTest {
    private val enabled = AppConfig("https://api.test")
    private val messages = AppMessages()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() {
        managers.forEach { it.close() }
        Dispatchers.resetMain()
    }

    private val managers = mutableListOf<SessionManager>()

    private class FakeAuth(var profileResult: Result<UserProfile>, private val onProfile: suspend () -> Unit = {}) : AuthRepository {
        var profileCalls = 0
        override suspend fun login(email: String, password: String): Result<Unit> = Result.Success(Unit)
        override suspend fun profile(): Result<UserProfile> {
            profileCalls++
            onProfile()
            return profileResult
        }
    }

    private val profile = UserProfile("u1", "user@example.test")

    private fun viewModel(
        tokens: InMemoryTokenProvider,
        auth: FakeAuth = FakeAuth(Result.Success(profile)),
        config: AppConfig = enabled,
    ): SessionViewModel {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val manager = SessionManager(config, tokens, CurrentUser(auth, tokens, scope), SessionCleaner(tokens), object : SessionHooks {}, messages, scope)
        managers += manager
        return SessionViewModel(manager)
    }

    @Test
    fun without_a_backend_there_is_no_sign_in() = runTest {
        val model = viewModel(InMemoryTokenProvider(), config = AppConfig())

        assertEquals(SessionState.SIGNED_IN, model.session.value.state)
    }

    @Test
    fun without_tokens_the_user_is_signed_out_and_signing_in_opens_the_session_without_a_check() = runTest {
        val tokens = InMemoryTokenProvider()
        // The server never answers: the profile is loaded, but the session does not wait for it.
        val auth = FakeAuth(Result.Success(profile)) { awaitCancellation() }
        val model = viewModel(tokens, auth)
        assertEquals(SessionState.SIGNED_OUT, model.session.value.state)

        tokens.save("a", "r")

        assertEquals(SessionState.SIGNED_IN, model.session.value.state)
        assertEquals(1, auth.profileCalls)
    }

    @Test
    fun a_stored_session_is_checked_once_and_kept_when_valid() = runTest {
        val auth = FakeAuth(Result.Success(profile))
        val model = viewModel(InMemoryTokenProvider("a", "r"), auth)
        advanceUntilIdle()

        assertEquals(SessionState.SIGNED_IN, model.session.value.state)
        assertEquals(1, auth.profileCalls)
    }

    @Test
    fun a_network_failure_keeps_the_user_signed_in() = runTest {
        val auth = FakeAuth(Result.Error(AppError(ErrorKind.NETWORK_UNREACHABLE)))
        val model = viewModel(InMemoryTokenProvider("a", "r"), auth)
        advanceUntilIdle()

        assertEquals(SessionState.SIGNED_IN, model.session.value.state)
        assertNull(messages.current.value)
    }

    @Test
    fun a_temporary_failure_of_any_kind_keeps_the_user_signed_in() = runTest {
        for (kind in listOf(ErrorKind.TIMEOUT, ErrorKind.RATE_LIMITED, ErrorKind.SERVER, ErrorKind.UNAUTHORIZED, ErrorKind.UPDATE_REQUIRED)) {
            val tokens = InMemoryTokenProvider("a", "r")
            val model = viewModel(tokens, FakeAuth(Result.Error(AppError(kind))))
            advanceUntilIdle()

            assertEquals(SessionState.SIGNED_IN, model.session.value.state, "$kind")
            assertEquals("r", tokens.refreshToken(), "$kind")
        }
    }

    @Test
    fun a_deleted_account_signs_out() = runTest {
        val auth = FakeAuth(Result.Error(AppError(ErrorKind.NOT_FOUND, code = "identity.user.not_found")))
        val model = viewModel(InMemoryTokenProvider("a", "r"), auth)
        advanceUntilIdle()

        assertEquals(SessionState.SIGNED_OUT, model.session.value.state)
        messages.dismiss()
    }

    @Test
    fun a_rejected_session_signs_out_and_explains_why() = runTest {
        val tokens = InMemoryTokenProvider("a", "r")
        // The HTTP client ends the session itself when the refresh token is rejected; see HttpClientTest.
        val auth = FakeAuth(Result.Error(AppError(ErrorKind.UNAUTHORIZED))) { tokens.clear() }
        val model = viewModel(tokens, auth)
        advanceUntilIdle()

        assertEquals(SessionState.SIGNED_OUT, model.session.value.state)
        assertEquals(AppError(ErrorKind.UNAUTHORIZED, code = "session.expired"), assertNotNull(messages.current.value).content)
        messages.dismiss()
    }

    @Test
    fun signing_out_by_choice_posts_no_message() = runTest {
        val tokens = InMemoryTokenProvider("a", "r")
        val model = viewModel(tokens)
        advanceUntilIdle()

        model.signOut()
        advanceUntilIdle()

        assertEquals(SessionState.SIGNED_OUT, model.session.value.state)
        assertNull(messages.current.value)
    }

    @Test
    fun a_session_that_ends_by_itself_posts_a_message() = runTest {
        val tokens = InMemoryTokenProvider("a", "r")
        val model = viewModel(tokens)
        advanceUntilIdle()

        tokens.clear()
        advanceUntilIdle()

        assertEquals(SessionState.SIGNED_OUT, model.session.value.state)
        assertNotNull(messages.current.value)
        messages.dismiss()
    }
}
