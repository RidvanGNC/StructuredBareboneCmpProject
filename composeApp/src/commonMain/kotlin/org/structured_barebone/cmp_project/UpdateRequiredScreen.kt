package org.structured_barebone.cmp_project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.cmp_project.resources.Res
import org.structured_barebone.cmp_project.resources.update_action
import org.structured_barebone.cmp_project.resources.update_open_failed
import org.structured_barebone.cmp_project.resources.update_required_message
import org.structured_barebone.cmp_project.resources.update_required_title
import org.structured_barebone.ui.StateMessage

/**
 * Replaces the app when the server no longer supports this version. The button opens [updateUrl] (see
 * `AppConfig.updateUrl`); without an address there is no button.
 */
@Composable
fun UpdateRequiredScreen(updateUrl: String?) {
    val uriHandler = LocalUriHandler.current
    var openFailed by rememberSaveable { mutableStateOf(false) }

    StateMessage(
        title = stringResource(Res.string.update_required_title),
        message = if (openFailed && updateUrl != null) {
            stringResource(Res.string.update_open_failed, updateUrl)
        } else {
            stringResource(Res.string.update_required_message)
        },
        actionLabel = stringResource(Res.string.update_action),
        onAction = updateUrl?.let { url ->
            {
                // A device without a browser throws; the user can still read the address.
                openFailed = runCatching { uriHandler.openUri(url) }.isFailure
            }
        },
    )
}
