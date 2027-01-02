package org.structured_barebone.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.resources.Res
import org.structured_barebone.ui.resources.action_back
import org.structured_barebone.ui.resources.action_retry
import org.structured_barebone.ui.resources.ic_back

/** Actions of the app itself that every [ScreenHeader] shows after its own; provided by the navigation. */
val LocalHeaderActions = staticCompositionLocalOf<@Composable () -> Unit> { {} }

/**
 * Title bar of a screen.
 *
 * @param onBack shows a labelled back button; pass it on every screen that was opened from another one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(title, modifier = Modifier.semantics { heading() }) },
        modifier = modifier,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(Res.drawable.ic_back), contentDescription = stringResource(Res.string.action_back))
                }
            }
        },
        actions = {
            actions()
            LocalHeaderActions.current()
        },
    )
}

/**
 * Keeps [content] clear of the keyboard, the system bars and display cutouts. Only the part that really overlaps
 * this element counts, so a bar above or below it is not added twice. [ScreenBody] has it already; a screen with
 * its own scrolling list wraps the list in it.
 */
@Composable
fun SafeArea(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    // Two boxes on purpose: an element with recalculateWindowInsets leaves its children at their old position when
    // only their size changes. The inner box always fills the outer one, so it never moves.
    Box(modifier = modifier.fillMaxSize().recalculateWindowInsets()) {
        Box(modifier = Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter, content = content)
    }
}

/**
 * Scrolling body of a screen. Content is centered and limited to [AppLayout.contentMaxWidth] so lines stay
 * readable on wide windows; a grid or dashboard passes [AppLayout.wideContentMaxWidth]. The focused field stays
 * visible above the keyboard.
 */
@Composable
fun ScreenBody(
    modifier: Modifier = Modifier,
    maxWidth: androidx.compose.ui.unit.Dp = AppLayout.contentMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    SafeArea(modifier) {
        Column(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            content = content,
        )
    }
}

/** A line or paragraph that explains a page or a section. */
@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier = modifier,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun LoadingIndicator(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/** A centered title and message with an optional action, for errors and empty states; screen readers announce it. */
@Composable
fun StateMessage(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = stringResource(Res.string.action_retry),
    onAction: (() -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxSize().padding(Spacing.xl), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                if (message != null) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (onAction != null && actionLabel != null) {
                Button(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}
