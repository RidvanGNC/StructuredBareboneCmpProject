package org.structured_barebone.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.LocalLayoutSize
import org.structured_barebone.theme.showsTwoPanes

/**
 * A list with its detail: side by side where both fit ([showsTwoPanes]), otherwise one at a time. The list keeps
 * its scroll position while the detail covers it. Beside each other only the list shows the [LocalHeaderActions].
 *
 * @param showDetail whether an entry is open. Without one, two panes still show [detail], which then tells the
 * user to choose an entry. In one pane the detail needs a way back: `ScreenHeader(onBack = ...)`.
 */
@Composable
fun ListDetailLayout(
    showDetail: Boolean,
    list: @Composable () -> Unit,
    detail: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val twoPanes = LocalLayoutSize.current.showsTwoPanes
    val savedState = rememberSaveableStateHolder()
    Row(modifier = modifier.fillMaxSize()) {
        if (twoPanes || !showDetail) {
            Box(modifier = if (twoPanes) Modifier.width(AppLayout.listPaneWidth).fillMaxHeight() else Modifier.weight(1f)) {
                savedState.SaveableStateProvider(LIST_KEY, list)
            }
        }
        if (twoPanes) VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (twoPanes || showDetail) {
            Box(modifier = Modifier.weight(1f)) {
                // One call for both cases, so the detail keeps its state when the window is resized.
                val headerActions: @Composable () -> Unit = if (twoPanes) ({}) else LocalHeaderActions.current
                CompositionLocalProvider(LocalHeaderActions provides headerActions, detail)
            }
        }
    }
}

private const val LIST_KEY = "list"
