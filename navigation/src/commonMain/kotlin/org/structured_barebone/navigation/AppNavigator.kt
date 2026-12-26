package org.structured_barebone.navigation

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.toRoute

/**
 * How a page or slot moves through the app. Pages get their own one, which does nothing once the page was left: the
 * second click of a double click neither opens a page twice nor goes back two pages.
 */
class AppNavigator internal constructor(
    private val navController: NavController,
    private val features: AppFeatures,
    private val page: NavBackStackEntry? = null,
) {
    /** Opens the page of [route] on top of the current one; does nothing when exactly that page is open. */
    fun open(route: Any) = ifCurrent {
        val current = navController.currentBackStackEntry
        val isOpen = current?.destination?.hasRoute(route::class) == true && current.toRoute<Any>(route::class) == route
        if (!isOpen) navController.navigate(route)
    }

    /** Returns to the page before; does nothing on the first one. */
    fun back() = ifCurrent {
        if (canGoBack) navController.popBackStack()
    }

    internal val canGoBack: Boolean get() = navController.previousBackStackEntry != null

    /**
     * Does what a click on a menu entry does: every entry keeps the pages that were opened from it, and choosing the
     * entry that is already selected returns to its first page.
     */
    fun openTopLevel(route: Any) = ifCurrent {
        val selected = isSelected(route)
        if (navController.currentDestination?.hasRoute(route::class) == true) return@ifCurrent
        if (selected && navController.popBackStack(route::class, inclusive = false)) return@ifCurrent
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = !selected
        }
        // The restored pages can end with one of another entry that was opened from here.
        if (!isSelected(route)) navController.popBackStack(route::class, inclusive = false)
    }

    private fun isSelected(route: Any) = features.menuRouteOf(navController.currentDestination) == route::class

    private inline fun ifCurrent(action: () -> Unit) {
        if (page == null || navController.currentBackStackEntry?.id == page.id) action()
    }
}
