package org.structured_barebone.packages.sample.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.structured_barebone.packages.sample.resources.*
import org.structured_barebone.packages.sample.viewmodel.SampleRecordViewModel
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.LoadingIndicator
import org.structured_barebone.ui.RowDivider
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.StateMessage
import org.structured_barebone.ui.errorText

/** The example of a sub page: it was opened from the list, takes a parameter and has a way back. */
@Composable
internal fun SampleRecordScreen(id: Int, onBack: () -> Unit) {
    val viewModel: SampleRecordViewModel = koinViewModel { parametersOf(id) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column {
        ScreenHeader(stringResource(Res.string.record_details), onBack = onBack)
        when (val current = state) {
            SampleRecordViewModel.UiState.Loading -> LoadingIndicator()
            is SampleRecordViewModel.UiState.Error -> StateMessage(
                title = errorText(current.error),
                onAction = viewModel::refresh,
            )
            is SampleRecordViewModel.UiState.Success -> ScreenBody {
                val record = current.record
                SectionCard {
                    ListRow(stringResource(Res.string.record_name), subtitle = record.title)
                    RowDivider()
                    ListRow(stringResource(Res.string.record_status), trailing = { RecordStatus(record) })
                }
                Text(
                    stringResource(Res.string.record_fixture_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
