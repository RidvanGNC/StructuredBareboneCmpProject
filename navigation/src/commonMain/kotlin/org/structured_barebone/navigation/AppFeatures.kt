package org.structured_barebone.navigation

import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.feature.FeatureModule
import kotlin.reflect.KClass

/**
 * The features of the app, the [base] first. Incomplete or contradictory registrations are refused when the value is
 * created, so the app does not start with half a feature.
 *
 * @property showMenu false draws neither the bottom bar nor the side rail; the pages are opened through [AppNavigator].
 */
class AppFeatures(
    val base: AppFeature,
    val features: List<AppFeature> = emptyList(),
    val showMenu: Boolean = true,
) {
    private val all = listOf(base) + features

    val modules: List<FeatureModule> = all.map { it.module }

    internal val pages: List<FeaturePage<*>> = all.flatMap { it.pages }
    internal val startPage: Any
    private val menu = all.flatMap { it.menu }.sortedBy { it.order }
    private val slots = all.flatMap { it.slots }.sortedBy { it.order }
    private val signInLinks: List<LinkPath> = all.flatMap { it.signInLinks }.map(::LinkPath)

    /** `/notes/new` before `/notes/{id}`, which would take it as well. */
    private val pageLinks = pages.flatMap { page -> page.links.map { it to page } }.sortedBy { (link, _) -> link.shape }
    private val moduleIds: Map<FeaturePart, String> =
        all.flatMap { feature -> feature.parts().map { it to feature.module.id } }.toMap()

    init {
        val startPages = features.mapNotNull { it.startPage }
        val start = startPages.firstOrNull() ?: base.startPage
        val problems = problems() + buildList {
            if (startPages.size > 1) add("More than one feature names a start page: $startPages")
            if (start == null) add("There is no start page")
            if (start != null && pageOf(start::class) == null) add("The start page $start has no page")
        }
        require(problems.isEmpty()) { "Incomplete feature registration:\n" + problems.joinToString("\n") }
        startPage = checkNotNull(start)
    }

    private fun AppFeature.parts(): List<FeaturePart> = pages + menu + slots

    private fun problems(): List<String> = buildList {
        val menuRoutes = menu.map { it.route::class }
        val parents = menuRoutes + all.flatMap { it.hiddenMenuEntries }
        modules.map { it.id }.duplicates().forEach { add("Module id $it is used twice") }
        modules.forEach { module ->
            modules.filter { it.id in module.excludes }.forEach { add("The modules ${module.id} and ${it.id} cannot be in one app") }
        }
        pages.map { it.route }.duplicates().forEach { add("Two pages have the route ${it.simpleName}") }
        menuRoutes.duplicates().forEach { add("Two menu entries open ${it.simpleName}") }
        menuRoutes.filter { pageOf(it) == null }.forEach { add("The menu entry ${it.simpleName} has no page") }
        pages.forEach { page ->
            val name = page.route.simpleName
            if (page.parent != null && page.parent !in parents) add("The parent ${page.parent.simpleName} of $name is not a menu entry")
            if (page.parent != null && page.route in menuRoutes) add("$name has a parent and a menu entry; it can only have one")
        }
        pages.forEach { addAll(it.linkProblems()) }
        signInLinks.forEach { addAll(it.problems(route = null)) }
        (pageLinks.map { it.first } + signInLinks).map { it.shape }.duplicates().forEach { add("The link $it is declared twice") }
        all.forEach { feature ->
            val unknown = feature.parts().mapNotNull { it.featureId }.toSet() - feature.module.featureIds.toSet()
            if (unknown.isNotEmpty()) add("Module ${feature.module.id} does not declare the feature ids $unknown")
        }
    }

    private fun <T> List<T>.duplicates(): Set<T> = groupBy { it }.filterValues { it.size > 1 }.keys

    /** The route of the page that a link with this path opens. */
    internal fun linkedPage(path: List<String>): Any? {
        val (values, page) = pageLinks.firstNotNullOfOrNull { (link, page) -> link.match(path)?.let { it to page } } ?: return null
        return page.fromLink(values)
    }

    /** The declared path when a link with this path belongs to the sign-in. */
    internal fun signInPath(path: List<String>): String? = signInLinks.firstOrNull { it.match(path) != null }?.shape

    private fun pageOf(route: KClass<*>): FeaturePage<*>? = pages.firstOrNull { it.route == route }

    /** The route of the menu entry a page belongs to: its parent, or the page itself. */
    internal fun menuRouteOf(destination: NavDestination?): KClass<*>? =
        destination?.let { current -> pages.firstOrNull { current.hasRoute(it.route) } }?.let { it.parent ?: it.route }

    /** Whether the user may see the page of [route] right now. */
    internal fun isPageVisible(route: Any, access: FeatureAccess): Boolean = pageOf(route::class)?.let { isVisible(it, access) } == true

    /** Whether the user may see [part] right now. */
    internal fun isVisible(part: FeaturePart, access: FeatureAccess, guestContent: String? = part.guestContent): Boolean =
        access.allows(moduleIds.getValue(part), part.featureId, part.permissions, guestContent)

    internal fun visibleMenu(access: FeatureAccess): List<MenuEntry> = menu.filter { entry ->
        val page = pageOf(entry.route::class)
        page != null && isVisible(page, access) && isVisible(entry, access, entry.guestContent ?: page.guestContent)
    }

    /**
     * The start page, or the first menu entry while the user may not see that page.
     *
     * @param preferred the [routeName] of the one that is taken instead while the user may see it, and as long as nobody
     * knows whether the user may.
     */
    internal fun visibleStartPage(access: FeatureAccess, preferred: String? = null): Any {
        if (!access.permissionsKnown) {
            (listOf(startPage) + menu.map { it.route }).firstOrNull { routeName(it) == preferred }?.let { return it }
        }
        val own = startPage.takeIf { isPageVisible(it, access) }
        val candidates = listOfNotNull(own) + visibleMenu(access).map { it.route }
        return candidates.firstOrNull { routeName(it) == preferred } ?: candidates.firstOrNull() ?: startPage
    }

    /** Names the page of [route] in saved state. */
    internal fun routeName(route: Any): String =
        requireNotNull(pageOf(route::class)) { "The route $route has no page" }.name

    /** [route] as text that [decode] understands, also in a new process. */
    internal fun encode(route: Any): String = routeName(route) + "\n" + pageOf(route::class)?.encode(route)

    /** Null when the page no longer exists, for example after an update of the app. */
    internal fun decode(text: String): Any? =
        pages.firstOrNull { it.name == text.substringBefore('\n') }?.decode(text.substringAfter('\n'))

    /** With the position among all contributions, which is the same after a restart; saved state is found again by it. */
    internal fun visibleSlots(slot: AppSlot, access: FeatureAccess): List<IndexedValue<SlotContent>> =
        slots.withIndex().filter { (_, content) -> content.slot == slot && isVisible(content, access) }
}
