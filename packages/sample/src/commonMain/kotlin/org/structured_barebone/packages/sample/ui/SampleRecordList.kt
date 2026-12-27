package org.structured_barebone.packages.sample.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.packages.sample.data.SampleRecord
import org.structured_barebone.packages.sample.data.SampleRecordQuery
import org.structured_barebone.packages.sample.resources.*
import org.structured_barebone.theme.LayoutSize
import org.structured_barebone.theme.LocalLayoutSize
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.ListRowSkeleton
import org.structured_barebone.ui.PagedLazyGrid
import org.structured_barebone.ui.PagedLazyList
import org.structured_barebone.ui.SafeArea
import org.structured_barebone.ui.SearchField
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.StatusBadge
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import org.structured_barebone.viewmodel.PagedList

/**
 * The example of a list screen: a list on phones, a grid on wider windows, both bound to the same [PagedList]. The
 * record opens as a page of its own; back returns to the same place in the list.
 *
 * @param onSignIn given while a guest sees only the first records.
 */
@Composable
internal fun SampleRecordList(
    records: PagedList<SampleRecordQuery, SampleRecord>,
    onOpen: (id: Int) -> Unit,
    onSignIn: (() -> Unit)?,
) = SafeArea {
    val state by records.state.collectAsStateWithLifecycle()
    LaunchedEffect(records) { records.start() }

    // Shared by both layouts, so a resized window stays where it was.
    val scrollState = rememberLazyGridState()
    val header = @Composable { RecordsHeader(state.query, onQuery = records::setQuery, onRefresh = records::refresh) }
    if (LocalLayoutSize.current == LayoutSize.Compact) {
        PagedLazyList(
            state = state,
            key = { it.id },
            emptyTitle = stringResource(Res.string.records_empty),
            onLoadMore = records::loadMore,
            onRetry = records::retry,
            scrollState = scrollState,
            header = header,
            onSignIn = onSignIn,
        ) { record -> RecordRow(record, onOpen) }
    } else {
        PagedLazyGrid(
            state = state,
            key = { it.id },
            emptyTitle = stringResource(Res.string.records_empty),
            onLoadMore = records::loadMore,
            onRetry = records::retry,
            scrollState = scrollState,
            header = header,
            onSignIn = onSignIn,
            skeleton = { SectionCard { ListRowSkeleton() } },
        ) { record -> SectionCard { RecordRow(record, onOpen) } }
    }
}

@Composable
private fun RecordsHeader(
    query: SampleRecordQuery,
    onQuery: (query: SampleRecordQuery, typing: Boolean) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            stringResource(Res.string.records_fixture_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SearchField(
            value = query.text,
            onValueChange = { onQuery(query.copy(text = it), true) },
            label = stringResource(Res.string.records_search),
        )
        // With a large font not everything fits side by side; a Row would leave no width for the button.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), itemVerticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = query.openOnly,
                onClick = { onQuery(query.copy(openOnly = !query.openOnly), false) },
                label = { Text(stringResource(Res.string.records_open_only)) },
            )
            FilterChip(
                selected = query.newestFirst,
                onClick = { onQuery(query.copy(newestFirst = !query.newestFirst), false) },
                label = { Text(stringResource(Res.string.records_newest_first)) },
            )
            IconButton(onClick = onRefresh) {
                Icon(painterResource(UiRes.drawable.ic_refresh), contentDescription = stringResource(UiRes.string.action_refresh))
            }
        }
    }
}

@Composable
private fun RecordRow(record: SampleRecord, onOpen: (id: Int) -> Unit) {
    ListRow(title = record.title, trailing = { RecordStatus(record) }, onClick = { onOpen(record.id) })
}

@Composable
internal fun RecordStatus(record: SampleRecord) {
    if (record.open) {
        StatusBadge(stringResource(Res.string.record_open), container = MaterialTheme.colorScheme.primaryContainer)
    } else {
        StatusBadge(stringResource(Res.string.record_done), container = MaterialTheme.colorScheme.surfaceContainerHighest)
    }
}
