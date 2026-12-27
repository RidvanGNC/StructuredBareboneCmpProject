package org.structured_barebone.feature

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountPermissionsTest {
    private val tokens = InMemoryTokenProvider()
    private var granted = setOf("notes.note.read")
    private var reachable = true
    private val users = object : UserRepository {
        override suspend fun profile() =
            if (reachable) Result.Success(UserProfile("u1", "user@example.test", permissions = granted))
            else Result.Error(AppError(ErrorKind.SERVER))
    }

    private fun TestScope.permissions(config: AppConfig, check: suspend (AccountPermissions, CurrentUser) -> Unit) = runTest {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val user = CurrentUser(users, tokens, scope)
        val manager = SessionManager(config, tokens, user, SessionCleaner(tokens), object : SessionHooks {}, AppMessages(), scope)
        manager.start()
        check(AccountPermissions(config, user), user)
        manager.close()
    }

    @Test
    fun a_user_holds_what_the_server_names_and_a_refresh_changes_it() = TestScope().permissions(AppConfig("https://api.test")) { permissions, user ->
        tokens.save("a", "r")
        assertTrue(permissions.holdsAll(emptySet()))
        assertTrue(permissions.holdsAll(setOf("notes.note.read")))
        assertFalse(permissions.holdsAll(setOf("notes.note.read", "notes.note.write")))

        granted = setOf("notes.note.read", "notes.note.write")
        user.refresh()

        assertTrue(permissions.holdsAll(setOf("notes.note.read", "notes.note.write")))
    }

    @Test
    fun a_server_that_cannot_be_reached_leaves_the_permissions_unknown_until_it_answers() =
        TestScope().permissions(AppConfig("https://api.test")) { permissions, _ ->
            assertTrue(permissions.known, "nobody is signed in")
            reachable = false
            tokens.save("a", "r")
            assertFalse(permissions.loading.first())
            assertFalse(permissions.known)

            reachable = true
            granted = emptySet()
            permissions.refresh()
            assertTrue(permissions.known)

            reachable = false
            permissions.refresh()
            assertTrue(permissions.known, "the last answer counts")
        }

    @Test
    fun nobody_and_a_guest_hold_nothing() {
        for (mode in listOf(AccountMode.REQUIRED, AccountMode.OPTIONAL)) {
            TestScope().permissions(AppConfig("https://api.test", accountMode = mode)) { permissions, _ ->
                assertFalse(permissions.holdsAll(setOf("notes.note.read")), "$mode")
                assertTrue(permissions.holdsAll(emptySet()), "$mode")
            }
        }
    }

    @Test
    fun without_accounts_a_declared_permission_hides_nothing() = TestScope().permissions(AppConfig("https://api.test", accountMode = AccountMode.NONE)) { permissions, _ ->
        assertTrue(permissions.holdsAll(setOf("notes.note.read")))
    }

    @Test
    fun changes_are_announced_after_the_new_answer_is_in_place() = TestScope().permissions(AppConfig("https://api.test")) { permissions, user ->
        val seen = mutableListOf<Boolean>()
        val watching = CoroutineScope(UnconfinedTestDispatcher()).launch {
            permissions.changes.collect { seen += permissions.holdsAll(setOf("notes.note.write")) }
        }
        tokens.save("a", "r")
        granted = setOf("notes.note.write")
        user.refresh()
        user.refresh()
        tokens.clear()
        watching.cancel()

        assertEquals(listOf(false, false, true, false), seen, "at first, signed in, granted, signed out")
    }
}
