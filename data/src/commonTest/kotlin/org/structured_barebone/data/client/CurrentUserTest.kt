package org.structured_barebone.data.client

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The user state as [SessionManager] drives it. */
@OptIn(ExperimentalCoroutinesApi::class)
class CurrentUserTest {
    private val tokens = InMemoryTokenProvider()
    private val managers = mutableListOf<SessionManager>()
    private var requests = 0

    /** Answers with the access token as the user id, like a server that reads the token. */
    private var answer: suspend (token: String) -> Result<UserProfile> = { Result.Success(profile(it)) }

    private fun profile(id: String, vararg permissions: String) = UserProfile(id, "$id@example.test", permissions = permissions.toSet())

    private fun TestScope.start(): CurrentUser {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val users = object : UserRepository {
            override suspend fun profile(): Result<UserProfile> {
                requests++
                return answer(tokens.accessToken().orEmpty())
            }
        }
        val user = CurrentUser(users, tokens, scope)
        managers += SessionManager(AppConfig("https://api.test"), tokens, user, SessionCleaner(tokens), object : SessionHooks {}, AppMessages(), scope)
        managers.last().start()
        return user
    }

    @AfterTest
    fun tearDown() = managers.forEach { it.close() }

    @Test
    fun a_stored_session_asks_for_the_profile_once_including_the_start_check() = runTest {
        tokens.save("a", "r")

        val user = start()

        assertEquals("a", user.state.value.profile?.id)
        assertEquals(1, requests)
    }

    @Test
    fun every_sign_in_asks_for_the_profile_once() = runTest {
        val user = start()
        assertEquals(UserState(), user.state.value)
        assertEquals(0, requests)

        tokens.save("a", "r")
        assertEquals("a", user.state.value.profile?.id)
        assertEquals(1, requests)

        tokens.renew(SessionTokens(user.state.value.sessionId!!, "a", "r2"))
        assertEquals(1, requests, "a token refresh is not a sign-in")

        tokens.clear()
        assertEquals(UserState(), user.state.value)
        tokens.save("b", "r")
        assertEquals("b", user.state.value.profile?.id)
        assertEquals(2, requests)
    }

    @Test
    fun a_late_answer_about_the_previous_user_is_never_shown_to_the_next() = runTest {
        val late = CompletableDeferred<Unit>()
        answer = { token ->
            if (token == "a") late.await()
            Result.Success(profile(token))
        }
        val user = start()
        tokens.save("a", "r")
        tokens.clear()
        tokens.save("b", "r")
        assertEquals("b", user.state.value.profile?.id)

        late.complete(Unit)

        assertEquals("b", user.state.value.profile?.id)
    }

    @Test
    fun a_refresh_brings_new_permissions_and_parallel_calls_share_one_request() = runTest {
        val user = start()
        tokens.save("a", "r")
        val granted = CompletableDeferred<Unit>()
        answer = {
            granted.await()
            Result.Success(profile(it, "notes.note.write"))
        }

        val refreshes = List(3) { async(UnconfinedTestDispatcher(testScheduler)) { user.refresh() } }
        assertEquals("a", user.state.value.profile?.id, "the old profile stays while the server is asked")
        granted.complete(Unit)
        refreshes.awaitAll()

        assertEquals(setOf("notes.note.write"), user.state.value.profile?.permissions)
        assertEquals(2, requests)
    }

    @Test
    fun a_failed_refresh_keeps_the_profile() = runTest {
        val user = start()
        tokens.save("a", "r")
        answer = { Result.Error(AppError(ErrorKind.SERVER)) }

        user.refresh()

        assertEquals("a", user.state.value.profile?.id)
        assertEquals(ErrorKind.SERVER, user.state.value.error?.kind)
    }

    @Test
    fun after_a_start_without_a_connection_the_profile_is_loaded_later() = runTest {
        answer = { Result.Error(AppError(ErrorKind.NETWORK_UNREACHABLE)) }
        tokens.save("a", "r")
        val user = start()
        assertNull(user.state.value.profile)
        assertEquals(1, requests)

        answer = { Result.Success(profile(it)) }
        advanceTimeBy(16_000)
        assertEquals("a", user.state.value.profile?.id)

        advanceTimeBy(600_000)
        assertEquals(2, requests, "it stops asking once the user is known")
    }

    @Test
    fun a_signed_out_user_is_not_asked_for_again() = runTest {
        answer = { Result.Error(AppError(ErrorKind.TIMEOUT)) }
        tokens.save("a", "r")
        val user = start()

        tokens.clear()
        advanceTimeBy(600_000)

        assertEquals(1, requests)
        assertNull(user.refresh())
    }
}
