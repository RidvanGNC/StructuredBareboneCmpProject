package org.structured_barebone.feature

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.test.runTest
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

    @Test
    fun changes_of_both_are_reported() = runTest {
        assertEquals(3, FeatureAccess(FeatureRegistry(modules, onlyRead), viewer).changes.count())
    }
}
