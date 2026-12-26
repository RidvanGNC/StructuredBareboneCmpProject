package org.structured_barebone.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.structured_barebone.data.domain.TemplateRepository
import org.structured_barebone.data.model.SampleRecord
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.Result

/** One fixture record; [id] is the parameter of its page. */
class SampleRecordViewModel(private val id: Int, private val templateRepository: TemplateRepository) : ViewModel() {
    sealed interface UiState {
        data object Loading : UiState
        data class Success(val record: SampleRecord) : UiState
        data class Error(val error: AppError) : UiState
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val result = templateRepository.record(id)) {
                is Result.Success -> UiState.Success(result.data)
                is Result.Error -> UiState.Error(result.error)
            }
        }
    }
}
