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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.navigation.resources.Res
import org.structured_barebone.navigation.resources.page_unavailable_message
import org.structured_barebone.navigation.resources.page_unavailable_title
import org.structured_barebone.theme.LayoutSize
import org.structured_barebone.theme.LocalLayoutSize
import org.structured_barebone.ui.LocalHeaderActions
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.StateMessage

/**
 * The signed-in app: a bottom bar on phones, a side rail on wider windows, and the pages of [features], as far as
 * [access] lets the user see them.
 */
@Composable
fun SetupNavGraph(
    features: AppFeatures,
    access: FeatureAccess,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    var accessRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(access) { access.changes.collect { accessRevision++ } }
    val visible = remember(features, access, accessRevision) { VisibleFeatures(features, access) }

    val navigator = remember(navController, features) { AppNavigator(navController, features) }
    val graph: NavGraphBuilder.() -> Unit = remember(navController, features) {
        { features.pages.forEach { addPage(it, navController, features) } }
    }
    val selected = features.menuRouteOf(backStackEntry?.destination)
    val menu = if (features.showMenu) visible.menu else emptyList()

    CompositionLocalProvider(
        LocalVisibleFeatures provides visible,
        LocalHeaderActions provides { FeatureSlot(AppSlot.TOP_BAR, navigator) },
    ) {
        if (LocalLayoutSize.current == LayoutSize.Compact) {
            Column(modifier = Modifier.fillMaxSize()) {
                AppNavHost(navController, visible.startPage, Modifier.weight(1f), graph)
                if (menu.isNotEmpty()) {
                    NavigationBar {
                        menu.forEach { entry ->
                            NavigationBarItem(
                                selected = entry.route::class == selected,
                                onClick = { navigator.openTopLevel(entry.route) },
                                icon = { Icon(painterResource(entry.icon), contentDescription = null) },
                                label = { Text(stringResource(entry.label)) },
                            )
                        }
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxSize()) {
                if (menu.isNotEmpty()) {
                    NavigationRail {
                        menu.forEach { entry ->
                            NavigationRailItem(
                                selected = entry.route::class == selected,
                                onClick = { navigator.openTopLevel(entry.route) },
                                icon = { Icon(painterResource(entry.icon), contentDescription = null) },
                                label = { Text(stringResource(entry.label)) },
                            )
                        }
                    }
                }
                AppNavHost(navController, visible.startPage, Modifier.weight(1f), graph)
            }
        }
    }
}

/** Every page is in the graph, visible or not, so a restored back stack always fits; the check is made when it is shown. */
private fun <T : Any> NavGraphBuilder.addPage(page: FeaturePage<T>, navController: NavHostController, features: AppFeatures) {
    composable(route = page.route) { entry ->
        val navigator = remember(entry) { AppNavigator(navController, features, entry) }
        if (LocalVisibleFeatures.current.allows(page)) {
            page.content(remember(entry) { entry.toRoute<T>(page.route) }, navigator)
        } else {
            PageUnavailable(onBack = navigator::back.takeIf { navigator.canGoBack })
        }
    }
}

@Composable
private fun PageUnavailable(onBack: (() -> Unit)?) {
    Column {
        ScreenHeader(stringResource(Res.string.page_unavailable_title), onBack = onBack)
        StateMessage(stringResource(Res.string.page_unavailable_message), actionLabel = null)
    }
}
