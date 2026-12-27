package org.structured_barebone.navigation

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow

/**
 * Stands between the signed-in user and the pages, for a choice that has to be made first, such as the organisation to
 * work in. One feature may register it in Koin; the shell asks it only while somebody is signed in, so neither the
 * sign-in screen nor a guest meets it.
 *
 * The page a guest signed in from stays through the choice. For that the feature also registers a
 * [SessionGate][org.structured_barebone.data.client.SessionGate].
 *
 * @property scope names the data the pages belong to, null while there is none. The first scope of a session takes over
 * the pages of the guest. When the scope is lost or another one follows, the shell drops the back stack, the view models
 * and the saved state, as it does for another user.
 * @property opened the scope whose pages may be shown. Until it is [scope], [content] is shown.
 * @property content what is shown in place of the pages. Its `scope` is [scope]: the view models of the scope before are
 * gone when an effect started here runs, so the effect can let requests name the new one and open it.
 */
class AppGate(
    val scope: StateFlow<String?>,
    val opened: StateFlow<String?>,
    val content: @Composable (scope: String?) -> Unit,
)
