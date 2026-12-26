package org.structured_barebone.packages.sample.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.structured_barebone.data.client.GuestAccess
import org.structured_barebone.data.model.GuestContent
import org.structured_barebone.packages.sample.SAMPLE_RECORDS
import org.structured_barebone.packages.sample.data.SampleRecordQuery
import org.structured_barebone.packages.sample.data.SampleRepository
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.Result
import org.structured_barebone.viewmodel.PagedList

internal class WorkspaceViewModel(
    private val repository: SampleRepository,
    guests: GuestAccess,
) : ViewModel() {
    sealed interface UiState {
        data object Loading : UiState
        data class Success(val value: String) : UiState
        data class Error(val error: AppError) : UiState
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** The fixture list; it loads when its section is opened. */
    val records = PagedList(
        initialQuery = SampleRecordQuery(),
        scope = viewModelScope,
        key = { it.id },
        load = repository::records,
    )

    /** Why the list is shorter for a guest; null for a signed-in user. */
    val recordsPreview: StateFlow<GuestContent?> =
        guests.previewFlow(SAMPLE_RECORDS).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        refresh()
        // The page stays open when a guest signs in, so what was loaded for the guest is loaded again.
        guests.signedIn.onEach { records.refresh() }.launchIn(viewModelScope)
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            when (val result = repository.status()) {
                is Result.Success -> _uiState.value = UiState.Success(result.data)
                is Result.Error -> _uiState.value = UiState.Error(result.error)
            }
        }
    }
}
