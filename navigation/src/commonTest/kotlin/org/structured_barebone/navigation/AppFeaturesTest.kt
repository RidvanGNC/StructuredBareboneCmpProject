package org.structured_barebone.navigation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.Serializable
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.feature.FeatureRegistry
import org.structured_barebone.feature.FeatureVisibilityPolicy
import org.structured_barebone.feature.UserPermissions
import org.structured_barebone.ui.resources.Res
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** What a registration must contain, and what the user sees of it. The behaviour in the app is in `FeaturePagesTest`. */
class AppFeaturesTest {
    @Serializable
    data object Home

    @Serializable
    data object Reports

    @Serializable
    data class Report(val id: String)

    private class NotSerializable

    private fun entry(route: Any, order: Int = 1_000, featureId: String? = null, permissions: Set<String> = emptySet()) =
        MenuEntry(route, Res.string.action_refresh, Res.drawable.ic_refresh, order, featureId, permissions)

    private val home = page<Home> { _, _ -> }
    private val base = AppFeature(FeatureModule("base", "1"), listOf(home), listOf(entry(Home, order = 100)), startPage = Home)
    private val module = FeatureModule("reports", "1", listOf("read", "export"))
    private val list = page<Reports>(featureId = "read") { _, _ -> }
    private fun detail(parent: KClass<*> = Reports::class) = page<Report>(parent) { _, _ -> }

    private fun assertRefused(expected: String, vararg features: AppFeature, base: AppFeature = this.base) {
        val message = assertFailsWith<IllegalArgumentException> { AppFeatures(base, features.toList()) }.message.orEmpty()
        assertTrue(expected in message, message)
    }

    @Test
    fun half_a_registration_is_refused() {
        assertRefused("The menu entry Reports has no page", AppFeature(module, menu = listOf(entry(Reports))))
        assertRefused("The parent Reports of Report is not a menu entry", AppFeature(module, listOf(list, detail())))
        assertRefused("Report has a parent and a menu entry", AppFeature(module, listOf(detail(Home::class)), listOf(entry(Report("1")))))
        assertRefused("Two pages have the route Home", AppFeature(module, listOf(home)))
        assertRefused("Two menu entries open Home", AppFeature(module, menu = listOf(entry(Home))))
        assertRefused("Module id base is used twice", AppFeature(FeatureModule("base", "2")))
        assertRefused("The start page Reports has no page", AppFeature(module, startPage = Reports))
        assertRefused("There is no start page", base = base.copy(startPage = null))
        assertRefused(
            "More than one feature names a start page",
            AppFeature(module, listOf(list), startPage = Reports),
            AppFeature(FeatureModule("other", "1"), startPage = Home),
        )
    }

    @Test
    fun a_feature_id_that_the_module_does_not_declare_is_refused_everywhere() {
        val expected = "Module reports does not declare the feature ids [write]"

        assertRefused(expected, AppFeature(module, listOf(page<Reports>(featureId = "write") { _, _ -> })))
        assertRefused(expected, AppFeature(module, listOf(list), listOf(entry(Reports, featureId = "write"))))
        assertRefused(expected, AppFeature(module, slots = listOf(SlotContent(AppSlot.HOME, featureId = "write") {})))
    }

    @Test
    fun a_route_without_a_serializer_is_refused_when_the_page_is_declared() {
        assertFailsWith<IllegalArgumentException> { page<NotSerializable> { _, _ -> } }
    }

    private val permissions = object : UserPermissions {
        var held = emptySet<String>()
        override val changes: Flow<Unit> = emptyFlow()
        override fun holdsAll(permissions: Set<String>) = held.containsAll(permissions)
    }

    private fun access(features: AppFeatures, policy: FeatureVisibilityPolicy) =
        FeatureAccess(FeatureRegistry(features.modules, policy), permissions)

    @Test
    fun the_menu_is_ordered_and_shows_only_entries_whose_page_the_user_may_see() {
        val features = AppFeatures(
            base,
            listOf(
                AppFeature(
                    module,
                    pages = listOf(list, page<Report>(permissions = setOf("reports.view")) { _, _ -> }),
                    menu = listOf(entry(Report("1")), entry(Reports, order = 1)),
                    startPage = Reports,
                ),
            ),
        )
        fun menu(policy: FeatureVisibilityPolicy) = features.visibleMenu(access(features, policy)).map { it.route }

        assertEquals(listOf(Reports, Home), menu { _, _ -> true })
        permissions.held = setOf("reports.view")
        assertEquals(listOf(Reports, Home, Report("1")), menu { _, _ -> true })
        assertEquals(listOf(Home, Report("1")), menu { _, feature -> feature == "export" })
        // A part without a feature id goes with its module.
        assertEquals(listOf<Any>(Home), menu { _, _ -> false })
    }

    @Test
    fun the_first_menu_entry_replaces_a_start_page_the_user_may_not_see() {
        val features = AppFeatures(base, listOf(AppFeature(module, listOf(list), listOf(entry(Reports)), startPage = Reports)))

        assertEquals(Reports, features.visibleStartPage(access(features) { _, _ -> true }))
        assertEquals(Home, features.visibleStartPage(access(features) { _, _ -> false }))
    }

    @Test
    fun a_product_replaces_a_base_page_or_hides_its_entry() {
        val own = AppFeature(module, listOf(page<Home> { _, _ -> }))

        val replaced = AppFeatures(base.withoutPage(Home::class), listOf(own))
        val hidden = AppFeatures(base.withoutMenuEntry(Home::class))

        assertEquals(own.pages, replaced.pages)
        assertTrue(hidden.visibleMenu(access(hidden) { _, _ -> true }).isEmpty())
        assertEquals(listOf<FeaturePage<*>>(home), hidden.pages)
    }
}
