package org.structured_barebone.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.UserState
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.Result

/** Shows the [CurrentUser], which is already loaded; opening the profile asks the server only after a failure. */
class ProfileViewModel(
    private val config: AppConfig,
    private val user: CurrentUser,
    private val messages: AppMessages,
) : ViewModel() {
    sealed interface UiState {
        data object Loading : UiState

        /** The app works without accounts. */
        data object NoAccount : UiState

        /** Accounts are optional and nobody is signed in. */
        data object Guest : UiState
        data class Success(val profile: UserProfile, val refreshing: Boolean = false) : UiState
        data class Error(val error: AppError) : UiState
    }

    val state: StateFlow<UiState> = user.state.map(::describe)
        .stateIn(viewModelScope, SharingStarted.Eagerly, describe(user.state.value))

    init {
        if (state.value is UiState.Error) refresh()
    }

    /** A failure replaces nothing: the loaded profile stays and the message strip tells the reason. */
    fun refresh() {
        viewModelScope.launch {
            val result = user.refresh()
            if (result is Result.Error && user.state.value.profile != null) {
                messages.post(AppMessage(MessageSeverity.ERROR, result.error))
            }
        }
    }

    private fun describe(user: UserState): UiState {
        val profile = user.profile
        val error = user.error
        return when {
            !config.authEnabled -> UiState.NoAccount
            user.sessionId == null -> UiState.Guest
            profile != null -> UiState.Success(profile, refreshing = user.loading)
            error != null -> UiState.Error(error)
            else -> UiState.Loading
        }
    }
}
