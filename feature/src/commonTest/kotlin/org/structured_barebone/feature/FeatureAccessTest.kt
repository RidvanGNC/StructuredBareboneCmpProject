package org.structured_barebone.feature

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.GuestAccess
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.SessionCleaner
import org.structured_barebone.data.client.SessionHooks
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.data.model.GuestContent
import org.structured_barebone.data.model.GuestLevel
import org.structured_barebone.data.model.GuestSetting
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.feature.FeatureAccess.Companion.OPEN_TO_GUESTS
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeatureAccessTest {
    private val modules = listOf(FeatureModule("reports", "1.0.0", listOf("read", "export")), FeatureModule("sync", "1.0.0"))

    private val onlyRead = object : FeatureVisibilityPolicy {
        override val changes: Flow<Unit> = flowOf(Unit)
        override fun isVisible(moduleId: String, featureId: String) = featureId == "read"
    }

    private val viewer = object : UserPermissions {
        override val changes: Flow<Unit> = flowOf(Unit, Unit)
        override fun holdsAll(permissions: Set<String>) = setOf("view").containsAll(permissions)
    }

    @Test
    fun the_policy_and_the_permissions_both_have_to_allow_it() {
        val access = FeatureAccess(FeatureRegistry(modules, onlyRead), viewer)

        assertTrue(access.allows("reports", "read", setOf("view")))
        assertFalse(access.allows("reports", "read", setOf("view", "edit")))
        assertFalse(access.allows("reports", "export", setOf("view")))
    }

    @Test
    fun a_part_of_the_whole_module_goes_with_the_module() {
        val none = FeatureAccess(FeatureRegistry(modules, FeatureVisibilityPolicy { _, _ -> false }))

        assertTrue(FeatureAccess(FeatureRegistry(modules, onlyRead)).allows("reports"))
        assertFalse(none.allows("reports"))
        assertTrue(none.allows("sync"))
        assertFalse(none.allows("missing"))
    }

    @Test
    fun a_declared_permission_is_refused_when_nobody_can_answer() {
        val access = FeatureAccess(FeatureRegistry(modules))

        assertTrue(access.allows("reports", "read"))
        assertFalse(access.allows("reports", "read", setOf("view")))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun a_guest_sees_only_open_content_and_a_user_what_either_rule_allows() = runTest {
        val config = AppConfig("https://api.test", accountMode = AccountMode.OPTIONAL)
        val tokens = InMemoryTokenProvider()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val users = object : UserRepository {
            override suspend fun profile() = Result.Success(UserProfile("u1", "user@example.test"))
        }
        val user = CurrentUser(users, tokens, scope)
        val setting = GuestSetting(enabled = true, listOf(GuestContent("reports.list", GuestLevel.PREVIEW)))
        val guests = GuestAccess(config, { Result.Success(setting) }, user)
        val access = FeatureAccess(FeatureRegistry(modules, onlyRead), viewer, guests)
        fun answers() = listOf(
            access.allows("reports", "read"),
            access.allows("reports", "read", setOf("view")),
            access.allows("reports", "read", setOf("edit"), guestContent = "reports.list"),
            access.allows("reports", "read", guestContent = "reports.other"),
            access.allows("reports", "read", guestContent = OPEN_TO_GUESTS),
            access.allows("reports", "export", guestContent = "reports.list"),
        )
        assertFalse(access.allows("reports", "read", guestContent = OPEN_TO_GUESTS), "closed until the server has opened it")

        val manager = SessionManager(config, tokens, user, SessionCleaner(tokens), object : SessionHooks {}, AppMessages(), scope, guests)
        manager.start()
        assertTrue(access.isGuest)
        assertEquals(listOf(false, false, true, false, true, false), answers())

        tokens.save("a", "r")
        assertFalse(access.isGuest)
        assertEquals(listOf(true, true, true, true, true, false), answers())
        manager.close()
    }

    @Test
    fun changes_of_both_are_reported() = runTest {
        assertEquals(3, FeatureAccess(FeatureRegistry(modules, onlyRead), viewer).changes.count())
    }
}
