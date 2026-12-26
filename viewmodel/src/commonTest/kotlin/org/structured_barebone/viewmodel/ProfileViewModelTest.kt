package org.structured_barebone.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.SessionCleaner
import org.structured_barebone.data.client.SessionHooks
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import org.structured_barebone.viewmodel.ProfileViewModel.UiState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    private val profile = UserProfile("u1", "user@example.test")
    private val messages = AppMessages()
    private val tokens = InMemoryTokenProvider()
    private var requests = 0
    private var answer: Result<UserProfile> = Result.Success(profile)
    private var manager: SessionManager? = null

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() {
        manager?.close()
        Dispatchers.resetMain()
    }

    private fun user(config: AppConfig): CurrentUser {
        val users = object : UserRepository {
            override suspend fun profile(): Result<UserProfile> {
                requests++
                return answer
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val user = CurrentUser(users, tokens, scope)
        manager = SessionManager(config, tokens, user, SessionCleaner(tokens), object : SessionHooks {}, messages, scope).also { it.start() }
        return user
    }

    @Test
    fun opening_the_profile_again_and_again_asks_the_server_only_once() = runTest {
        val config = AppConfig("https://api.test")
        val user = user(config)
        tokens.save("a", "r")

        repeat(3) { assertEquals(UiState.Success(profile), ProfileViewModel(config, user, messages).state.value) }

        assertEquals(1, requests)
    }

    @Test
    fun opening_the_profile_after_a_failure_tries_again() = runTest {
        val config = AppConfig("https://api.test")
        answer = Result.Error(AppError(ErrorKind.SERVER))
        val user = user(config)
        tokens.save("a", "r")
        assertIs<UiState.Error>(ProfileViewModel(config, user, messages).state.value)

        answer = Result.Success(profile)

        assertEquals(UiState.Success(profile), ProfileViewModel(config, user, messages).state.value)
    }

    @Test
    fun a_failed_refresh_keeps_the_profile_and_says_why() = runTest {
        val config = AppConfig("https://api.test")
        val user = user(config)
        tokens.save("a", "r")
        val model = ProfileViewModel(config, user, messages)
        assertNull(messages.current.value)

        answer = Result.Error(AppError(ErrorKind.TIMEOUT))
        model.refresh()

        assertEquals(UiState.Success(profile), model.state.value)
        assertEquals(AppError(ErrorKind.TIMEOUT), messages.current.value?.content)
    }

    @Test
    fun an_app_without_accounts_and_a_guest_have_no_profile() = runTest {
        for ((mode, expected) in listOf(AccountMode.NONE to UiState.NoAccount, AccountMode.OPTIONAL to UiState.Guest)) {
            val config = AppConfig("https://api.test", accountMode = mode)
            assertEquals(expected, ProfileViewModel(config, user(config), messages).state.value)
            manager?.close()
        }
        assertEquals(0, requests)
    }
}
