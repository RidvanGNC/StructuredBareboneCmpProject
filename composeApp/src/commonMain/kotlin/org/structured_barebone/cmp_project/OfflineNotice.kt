package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.structured_barebone.cmp_project.resources.Res
import org.structured_barebone.cmp_project.resources.offline_notice
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.ConnectivityMonitor
import org.structured_barebone.theme.LocalExtendedColors
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.resources.action_retry
import org.structured_barebone.ui.resources.Res as UiRes

/**
 * Shows [content] and, while the server cannot be reached, a line above it. Off unless [AppConfig.offlineNotice] is
 * set; without it nothing asks for the state of the connection.
 */
@Composable
fun OfflineNotice(content: @Composable () -> Unit) {
    if (!koinInject<AppConfig>().showsOfflineNotice) return content()

    val monitor: ConnectivityMonitor = koinInject()
    val online by monitor.online.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The server is asked only while the app is on the screen.
    LaunchedEffect(monitor, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { monitor.run() } }

    val offline = online == false
    Column(modifier = Modifier.fillMaxSize()) {
        if (offline) OfflineLine(onRetry = { monitor.check(quick = true) })
        // The line already keeps clear of everything at the top: the status bar and a cut-out that is higher.
        val top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
        Box(modifier = Modifier.weight(1f).then(if (offline) Modifier.consumeWindowInsets(top) else Modifier)) {
            content()
        }
    }
}

@Composable
private fun OfflineLine(onRetry: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    val colors = LocalExtendedColors.current
    Surface(color = colors.warningContainer, contentColor = colors.onWarningContainer) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(Res.string.offline_notice),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(
                enabled = !checking,
                onClick = {
                    scope.launch {
                        checking = true
                        try {
                            onRetry()
                        } finally {
                            checking = false
                        }
                    }
                },
            ) { Text(stringResource(UiRes.string.action_retry)) }
        }
    }
}
