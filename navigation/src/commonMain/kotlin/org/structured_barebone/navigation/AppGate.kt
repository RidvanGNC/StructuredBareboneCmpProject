package org.structured_barebone.navigation

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow

/**
 * Stands between the signed-in user and the pages, for a choice that has to be made first, such as the organisation to
 * work in. One feature may register it in Koin; the shell asks it only while somebody is signed in, so neither the
 * sign-in screen nor a guest meets it.
 *
 * @property scope names the data the open pages belong to, null while there is none. When it changes, the shell drops
 * the back stack, the view models and the saved state, as it does for another user.
 * @property content shows `pages` or something else in their place. Its `scope` is the one the pages are built for: the
 * view models of the scope before are gone when an effect started here runs.
 */
class AppGate(
    val scope: StateFlow<String?>,
    val content: @Composable (scope: String?, pages: @Composable () -> Unit) -> Unit,
)
