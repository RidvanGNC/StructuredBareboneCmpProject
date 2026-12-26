package org.structured_barebone.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.DefaultNavTransitions
import androidx.navigation.compose.NavHost
import org.structured_barebone.theme.LocalReduceMotion

/**
 * The navigation host with the page transitions of the platform, or none when the user asked for less motion. The pages
 * of features do not need it; it is for a small flow with a back stack of its own, such as pages around the sign-in.
 */
@Composable
fun AppNavHost(
    navController: NavHostController,
    startPage: Any,
    modifier: Modifier = Modifier,
    graph: NavGraphBuilder.() -> Unit,
) {
    val still = LocalReduceMotion.current
    val platform = DefaultNavTransitions
    NavHost(
        navController = navController,
        startDestination = startPage,
        modifier = modifier,
        enterTransition = if (still) ({ EnterTransition.None }) else platform.enterTransition,
        exitTransition = if (still) ({ ExitTransition.None }) else platform.exitTransition,
        popEnterTransition = if (still) ({ EnterTransition.None }) else platform.popEnterTransition(platform.enterTransition),
        popExitTransition = if (still) ({ ExitTransition.None }) else platform.popExitTransition(platform.exitTransition),
        predictivePopEnterTransition = if (still) ({ EnterTransition.None }) else platform.predictivePopEnterTransition,
        predictivePopExitTransition = if (still) ({ ExitTransition.None }) else platform.predictivePopExitTransition,
        builder = graph,
    )
}
