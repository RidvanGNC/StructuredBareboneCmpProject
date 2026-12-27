package org.structured_barebone.navigation

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import org.structured_barebone.feature.FeatureAccess

/**
 * The sign-in over the current page. It is part of the back stack, so back closes it, it survives a restarted process and
 * its form starts empty every time.
 *
 * @property continueAt the encoded route to open afterwards, see [AppFeatures.encode].
 */
@Serializable
internal data class SignInPage(val continueAt: String? = null)

/**
 * How a page or slot moves through the app. Pages get their own one, which does nothing once the page was left: the
 * second click of a double click neither opens a page twice nor goes back two pages.
 */
class AppNavigator internal constructor(
    private val navController: NavController,
    private val features: AppFeatures,
    private val access: FeatureAccess,
    private val page: NavBackStackEntry? = null,
) {
    /** Opens the page of [route] on top of the current one; does nothing when exactly that page is open. */
    fun open(route: Any) = open(route) {}

    private fun open(route: Any, options: NavOptionsBuilder.() -> Unit) = ifCurrent {
        val current = navController.currentBackStackEntry
        val isOpen = current?.destination?.hasRoute(route::class) == true && current.toRoute<Any>(route::class) == route
        if (!isOpen) navController.navigate(route, options)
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
        if (isOpen(route)) return@ifCurrent
        if (selected && navController.popBackStack(route::class, inclusive = false)) return@ifCurrent
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = !selected
        }
        // The restored pages can end with some of another entry that were opened from here. Only those go.
        while (!isSelected(route) && !isOpen(route)) if (!navController.popBackStack()) break
    }

    /**
     * Opens the sign-in over the current page. Cancelling returns to that page. After signing in it is still open, with
     * [continueAt] on top of it when given. A sign-in that is already open is replaced. For somebody who needs no sign-in
     * this opens [continueAt] at once.
     */
    fun signIn(continueAt: Any? = null) {
        if (access.isGuest) {
            open(SignInPage(continueAt?.let(features::encode))) { popUpTo<SignInPage> { inclusive = true } }
        } else if (continueAt != null) {
            open(continueAt)
        }
    }

    /**
     * Opens the page of a link on top of what is open, so back returns there, or to the start page of an app that was just
     * started. It takes the place of an open sign-in; a guest gets one first when the page needs an account.
     */
    internal fun openLink(route: Any) {
        if (access.isGuest && !features.isPageVisible(route, access)) return signIn(continueAt = route)
        navController.popBackStack(SignInPage::class, inclusive = true)
        open(route)
    }

    /** Shows the sign-in for its own link; one that is open stays as it is. */
    internal fun openSignInLink() {
        if (access.isGuest && navController.currentDestination?.hasRoute(SignInPage::class) != true) signIn()
    }

    /** Closes the sign-in, and what was opened from it, once somebody is signed in. */
    internal fun finishSignIn() {
        val signIn = try {
            navController.getBackStackEntry(SignInPage::class)
        } catch (_: IllegalArgumentException) {
            return
        }
        val continueAt = signIn.toRoute<SignInPage>().continueAt
        navController.popBackStack(SignInPage::class, inclusive = true)
        continueAt?.let(features::decode)?.let { open(it) }
    }

    private fun isOpen(route: Any) = navController.currentDestination?.hasRoute(route::class) == true

    private fun isSelected(route: Any) = features.menuRouteOf(navController.currentDestination) == route::class

    private inline fun ifCurrent(action: () -> Unit) {
        if (page == null || navController.currentBackStackEntry?.id == page.id) action()
    }
}
