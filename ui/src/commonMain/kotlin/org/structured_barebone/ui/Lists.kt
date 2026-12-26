package org.structured_barebone.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.PagedListState
import org.structured_barebone.shared.model.PagedPhase
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.IconSize
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.resources.Res
import org.structured_barebone.ui.resources.action_retry
import org.structured_barebone.ui.resources.action_sign_in
import org.structured_barebone.ui.resources.list_end
import org.structured_barebone.ui.resources.list_loading
import org.structured_barebone.ui.resources.list_loading_more
import org.structured_barebone.ui.resources.list_sign_in_for_more
import org.structured_barebone.ui.resources.message_reference

/**
 * The scrolling body of a list screen: one column of rows with dividers. See [PagedLazyGrid] for the parameters.
 */
@Composable
fun <T> PagedLazyList(
    state: PagedListState<*, T>,
    key: (T) -> Any,
    emptyTitle: String,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    scrollState: LazyGridState = rememberLazyGridState(),
    header: (@Composable () -> Unit)? = null,
    onSignIn: (() -> Unit)? = null,
    skeleton: @Composable () -> Unit = { ListRowSkeleton() },
    row: @Composable (T) -> Unit,
) {
    PagedLazyGrid(
        state = state,
        key = key,
        emptyTitle = emptyTitle,
        onLoadMore = onLoadMore,
        onRetry = onRetry,
        modifier = modifier,
        columns = GridCells.Fixed(1),
        maxWidth = AppLayout.contentMaxWidth,
        // Rows bring their own horizontal padding, so their click area reaches the edge.
        contentPadding = PaddingValues(vertical = Spacing.lg),
        spacing = Spacing.none,
        scrollState = scrollState,
        header = header?.let { { Box(Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm)) { it() } } },
        onSignIn = onSignIn,
        skeleton = {
            Column {
                skeleton()
                RowDivider()
            }
        },
        cell = {
            Column {
                row(it)
                RowDivider()
            }
        },
    )
}

/**
 * The scrolling body of a grid screen, bound to the state of a `PagedList`. Only visible cells are composed and the
 * next page is requested ([onLoadMore]) when less than one screen of items is left. It draws every phase itself:
 * skeletons, empty, error with [onRetry], loading more and the end.
 *
 * Do not put it into a `ScreenBody`, which scrolls too; content above the items goes into [header] and scrolls along.
 *
 * @param key identity of an item, the same as in the `PagedList`; a string or number, because Android saves it.
 * @param onSignIn pass it while a guest sees only a part of the list. The list then ends with "sign in to see more", also
 * when the server refuses the next page, instead of an end or an error.
 * @param skeleton one placeholder cell with the size of a real [cell].
 */
@Composable
fun <T> PagedLazyGrid(
    state: PagedListState<*, T>,
    key: (T) -> Any,
    emptyTitle: String,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    columns: GridCells = GridCells.Adaptive(AppLayout.gridMinCellWidth),
    maxWidth: Dp = AppLayout.wideContentMaxWidth,
    contentPadding: PaddingValues = PaddingValues(Spacing.lg),
    spacing: Dp = Spacing.md,
    scrollState: LazyGridState = rememberLazyGridState(),
    header: (@Composable () -> Unit)? = null,
    onSignIn: (() -> Unit)? = null,
    skeleton: @Composable () -> Unit = { ListRowSkeleton() },
    cell: @Composable (T) -> Unit,
) {
    LoadAhead(state, scrollState, onLoadMore)
    ScrollToTopOnNewQuery(state.query, scrollState)

    Column(modifier = modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        val phase = state.phase
        // Outside the scrolling content: the user may be far down when a refresh fails.
        if (phase is PagedPhase.RefreshFailed) {
            ListErrorRow(phase.error, onRetry, onSignIn, Modifier.widthIn(max = maxWidth))
        }
        Box(modifier = Modifier.weight(1f).widthIn(max = maxWidth).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = columns,
                state = scrollState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                if (header != null) fullWidthItem(HEADER_KEY) { header() }
                if (phase == PagedPhase.FirstLoad) {
                    items(SKELETON_COUNT) { index -> SkeletonCell(announce = index == 0, skeleton) }
                }
                items(state.items, key = key) { cell(it) }
                when (phase) {
                    PagedPhase.Empty -> fullWidthItem(MESSAGE_KEY) {
                        StateMessage(
                            title = emptyTitle,
                            message = onSignIn?.let { stringResource(Res.string.list_sign_in_for_more) },
                            actionLabel = stringResource(Res.string.action_sign_in),
                            onAction = onSignIn,
                        )
                    }
                    is PagedPhase.FirstPageFailed -> fullWidthItem(MESSAGE_KEY) {
                        val signIn = onSignIn.takeIf { phase.error.asksForAccount }
                        StateMessage(
                            title = errorText(phase.error),
                            message = phase.error.traceId?.let { stringResource(Res.string.message_reference, it) },
                            actionLabel = stringResource(if (signIn != null) Res.string.action_sign_in else Res.string.action_retry),
                            onAction = signIn ?: onRetry,
                        )
                    }
                    PagedPhase.LoadingMore -> fullWidthItem(FOOTER_KEY) { LoadingMoreRow() }
                    is PagedPhase.NextPageFailed -> fullWidthItem(FOOTER_KEY) {
                        if (onSignIn != null && phase.error.asksForAccount) SignInRow(onSignIn)
                        else ListErrorRow(phase.error, onRetry, onSignIn)
                    }
                    PagedPhase.End -> fullWidthItem(FOOTER_KEY) { if (onSignIn != null) SignInRow(onSignIn) else EndRow() }
                    else -> Unit
                }
            }
            if (phase == PagedPhase.Refreshing) {
                val description = stringResource(Res.string.list_loading)
                LinearProgressIndicator(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().semantics { contentDescription = description },
                )
            }
        }
    }
}

private fun LazyGridScope.fullWidthItem(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun LoadAhead(state: PagedListState<*, *>, scrollState: LazyGridState, onLoadMore: () -> Unit) {
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    val itemCount = state.items.size
    // A failed page or refresh is not repeated by itself; the user retries it.
    LaunchedEffect(scrollState, state.phase, itemCount) {
        if (state.phase != PagedPhase.Loaded) return@LaunchedEffect
        snapshotFlow {
            val visible = scrollState.layoutInfo.visibleItemsInfo
            visible.isNotEmpty() && visible.last().index + visible.size >= itemCount
        }.first { it }
        currentOnLoadMore()
    }
}

/** Only while the list is on screen: coming back to it keeps the restored scroll position. */
@Composable
private fun ScrollToTopOnNewQuery(query: Any?, scrollState: LazyGridState) {
    var shownQuery by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query != shownQuery) {
            shownQuery = query
            scrollState.scrollToItem(0)
        }
    }
}

/** Screen readers hear "loading" once instead of a number of blank rows. */
@Composable
private fun SkeletonCell(announce: Boolean, skeleton: @Composable () -> Unit) {
    val description = stringResource(Res.string.list_loading)
    Box(Modifier.clearAndSetSemantics { if (announce) contentDescription = description }) { skeleton() }
}

@Composable
private fun LoadingMoreRow() {
    val description = stringResource(Res.string.list_loading_more)
    Box(Modifier.fillMaxWidth().padding(Spacing.md), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(IconSize.md).semantics { contentDescription = description })
    }
}

@Composable
private fun ListErrorRow(error: AppError, onRetry: () -> Unit, onSignIn: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            errorText(error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        if (onSignIn != null && error.asksForAccount) {
            TextButton(onClick = onSignIn) { Text(stringResource(Res.string.action_sign_in)) }
        } else {
            TextButton(onClick = onRetry) { Text(stringResource(Res.string.action_retry)) }
        }
    }
}

/** Repeating the request does not help a guest here; signing in does. */
private val AppError.asksForAccount: Boolean get() = kind == ErrorKind.UNAUTHORIZED

/** The end of what a guest may see. */
@Composable
private fun SignInRow(onSignIn: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            stringResource(Res.string.list_sign_in_for_more),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onSignIn) { Text(stringResource(Res.string.action_sign_in)) }
    }
}

@Composable
private fun EndRow() {
    Text(
        stringResource(Res.string.list_end),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(Spacing.md),
    )
}

private const val HEADER_KEY = "paged-list-header"

/** In place of the items. Not the footer key: the grid follows the key at its top and would jump to the end. */
private const val MESSAGE_KEY = "paged-list-message"
private const val FOOTER_KEY = "paged-list-footer"

/** More than fit on a tall window; only the visible ones are composed. */
private const val SKELETON_COUNT = 30
