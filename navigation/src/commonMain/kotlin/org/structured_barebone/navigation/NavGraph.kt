package org.structured_barebone.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.navigation.resources.Res
import org.structured_barebone.navigation.resources.page_not_loaded_message
import org.structured_barebone.navigation.resources.page_unavailable_message
import org.structured_barebone.navigation.resources.page_unavailable_title
import org.structured_barebone.navigation.resources.sign_in_required_message
import org.structured_barebone.navigation.resources.sign_in_required_title
import org.structured_barebone.theme.LayoutSize
import org.structured_barebone.theme.LocalLayoutSize
import org.structured_barebone.ui.LoadingIndicator
import org.structured_barebone.ui.LocalHeaderActions
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.StateMessage
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_sign_in

/**
 * The open app: a bottom bar on phones, a side rail on wider windows, and the pages of [features], as far as
 * [access] lets the user or guest see them.
 *
 * @param links the links that opened the app; without it they open nothing.
 * @param signIn the sign-in screen, which a guest can open over any page; see [AppNavigator.signIn].
 */
@Composable
fun SetupNavGraph(
    features: AppFeatures,
    access: FeatureAccess,
    navController: NavHostController = rememberNavController(),
    links: AppLinks? = null,
    signIn: @Composable () -> Unit = {},
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    var accessRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(access) { access.changes.collect { accessRevision++ } }
    val visible = remember(features, access, accessRevision) { VisibleFeatures(features, access) }
    // Another start page resets the navigation: the open pages and their input are gone. So the one in use stays while the
    // user may see it. Only one that stands in for the start page is given up when that becomes visible, and only as long as
    // the user has not moved on from it. A guest keeps it in any case when signing in.
    var keptStartPage by rememberSaveable {
        mutableStateOf(if (access.isGuest) features.routeName(features.visibleStartPage(access)) else "")
    }
    val startPage = remember(visible) { features.visibleStartPage(access, preferred = keptStartPage) }
    val currentStartPage by rememberUpdatedState(startPage)
    DisposableEffect(navController, features) {
        val listener = NavController.OnDestinationChangedListener { controller, destination, _ ->
            val movedOn = destination.id != controller.graph.findStartDestination().id
            if (movedOn || currentStartPage == features.startPage) keptStartPage = features.routeName(currentStartPage)
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    val navigator = remember(navController, features, access) { AppNavigator(navController, features, access) }
    val currentSignIn by rememberUpdatedState(signIn)
    val graph: NavGraphBuilder.() -> Unit = remember(navController, features, access) {
        {
            features.pages.forEach { page -> addPage(page) { AppNavigator(navController, features, access, it) } }
            composable<SignInPage> { entry ->
                val signInNavigator = remember(entry) { AppNavigator(navController, features, access, entry) }
                SignInOverlay(onCancel = signInNavigator::back) { currentSignIn() }
            }
        }
    }
    LaunchedEffect(navigator, visible.isGuest) { if (!visible.isGuest) navigator.finishSignIn() }
    if (links != null) LaunchedEffect(links, navigator, visible) {
        // Otherwise another start page is about to reset the navigation. The effect starts again after that.
        fun settled() = startPage == features.visibleStartPage(access, preferred = keptStartPage)
        launch { links.signIn.filterNotNull().collect { if (settled()) navigator.openSignInLink() } }
        links.page.filterNotNull().collectLatest { route ->
            if (!features.isPageVisible(route, access)) access.loading.first { !it }
            if (settled()) {
                navigator.openLink(route)
                links.opened(route)
            }
        }
    }
    val selected = features.menuRouteOf(backStackEntry?.destination)
    val menu = if (features.showMenu) visible.menu else emptyList()
    // Behind the sign-in the menu is gone for everybody but keeps its place: a page that is resized while it leaves would
    // lose its scroll position.
    val signInOpen = backStackEntry?.destination?.hasRoute(SignInPage::class) == true
    val menuModifier = if (signInOpen) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier

    CompositionLocalProvider(
        LocalVisibleFeatures provides visible,
        LocalAppNavigator provides navigator,
        LocalHeaderActions provides { FeatureSlot(AppSlot.TOP_BAR, navigator) },
    ) {
        val compact = LocalLayoutSize.current == LayoutSize.Compact
        // One place for the pages in both layouts: they would lose their saved state if it changed with the window width.
        Row(modifier = Modifier.fillMaxSize()) {
            if (!compact && menu.isNotEmpty()) {
                NavigationRail(modifier = menuModifier) {
                    menu.forEach { entry ->
                        NavigationRailItem(
                            selected = entry.route::class == selected,
                            onClick = { navigator.openTopLevel(entry.route) },
                            enabled = !signInOpen,
                            icon = { Icon(painterResource(entry.icon), contentDescription = null) },
                            label = { Text(stringResource(entry.label)) },
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                AppNavHost(navController, startPage, Modifier.weight(1f), graph)
                if (compact && menu.isNotEmpty()) {
                    NavigationBar(modifier = menuModifier) {
                        menu.forEach { entry ->
                            NavigationBarItem(
                                selected = entry.route::class == selected,
                                onClick = { navigator.openTopLevel(entry.route) },
                                enabled = !signInOpen,
                                icon = { Icon(painterResource(entry.icon), contentDescription = null) },
                                label = { Text(stringResource(entry.label)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Every page is in the graph, visible or not, so a restored back stack always fits; the check is made when it is shown. */
private fun <T : Any> NavGraphBuilder.addPage(page: FeaturePage<T>, navigatorOf: (NavBackStackEntry) -> AppNavigator) {
    composable(route = page.route) { entry ->
        val navigator = remember(entry) { navigatorOf(entry) }
        val visible = LocalVisibleFeatures.current
        CompositionLocalProvider(LocalAppNavigator provides navigator) {
            when {
                visible.allows(page) -> page.content(remember(entry) { entry.toRoute<T>(page.route) }, navigator)
                visible.isGuest -> SignInRequired(navigator)
                else -> PageUnavailable(visible, navigator)
            }
        }
    }
}

@Composable
private fun SignInRequired(navigator: AppNavigator) {
    Column {
        ScreenHeader(stringResource(Res.string.sign_in_required_title), onBack = navigator.backOrNull())
        StateMessage(
            stringResource(Res.string.sign_in_required_message),
            actionLabel = stringResource(UiRes.string.action_sign_in),
            onAction = { navigator.signIn() },
        )
    }
}

/** The page must not be refused before the permissions are known: they are still on their way, or the server cannot be reached. */
@Composable
private fun PageUnavailable(visible: VisibleFeatures, navigator: AppNavigator) {
    val loading by visible.loading.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    when (loading) {
        null -> Unit
        true -> LoadingIndicator()
        false -> Column {
            ScreenHeader(stringResource(Res.string.page_unavailable_title), onBack = navigator.backOrNull())
            if (visible.permissionsKnown) {
                StateMessage(stringResource(Res.string.page_unavailable_message), actionLabel = null)
            } else {
                StateMessage(
                    stringResource(Res.string.page_not_loaded_message),
                    onAction = { scope.launch { visible.refreshPermissions() } },
                )
            }
        }
    }
}

private fun AppNavigator.backOrNull(): (() -> Unit)? = ::back.takeIf { canGoBack }
