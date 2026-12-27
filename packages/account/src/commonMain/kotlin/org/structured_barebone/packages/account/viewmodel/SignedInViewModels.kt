package org.structured_barebone.packages.account.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import org.structured_barebone.packages.account.data.AccountErrorCodes
import org.structured_barebone.packages.account.data.AccountRepository
import org.structured_barebone.packages.account.data.AccountSession
import org.structured_barebone.packages.account.session.AccountTexts
import org.structured_barebone.packages.account.session.SessionFarewell
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.Result

/** The server ends every session with the change, so the app signs out instead of failing some minutes later. */
internal class ChangePasswordViewModel(
    private val accounts: AccountRepository,
    private val farewell: SessionFarewell,
) : FormViewModel() {
    override val fields = listOf(Fields.CURRENT_PASSWORD, Fields.NEW_PASSWORD)

    override fun check(form: FormState) = checkNewPassword(form, Fields.NEW_PASSWORD)

    override suspend fun send(form: FormState) = farewell.signOutAfter(AccountTexts.PASSWORD_CHANGED) {
        accounts.changePassword(form[Fields.CURRENT_PASSWORD], form[Fields.NEW_PASSWORD])
    }
}

internal class DeleteAccountViewModel(
    private val accounts: AccountRepository,
    private val farewell: SessionFarewell,
) : FormViewModel() {
    override val fields = listOf(Fields.CURRENT_PASSWORD)

    override suspend fun send(form: FormState) = farewell.signOutAfter(AccountTexts.DELETED) {
        accounts.deleteAccount(form[Fields.CURRENT_PASSWORD])
    }
}

/** @property sessions null until they are loaded. */
internal data class SessionsState(val sessions: List<AccountSession>? = null, val error: AppError? = null)

internal class SessionsViewModel(
    private val accounts: AccountRepository,
    private val messages: AppMessages,
) : ViewModel() {
    private val mutableState = MutableStateFlow(SessionsState())
    val state: StateFlow<SessionsState> = mutableState.asStateFlow()

    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        loading?.cancel()
        mutableState.value = SessionsState()
        loading = viewModelScope.launch {
            mutableState.value = when (val result = accounts.sessions()) {
                is Result.Success -> SessionsState(sessions = result.data)
                is Result.Error -> SessionsState(error = result.error)
            }
        }
    }

    /** A session the server no longer knows has ended too. */
    fun end(session: AccountSession) {
        viewModelScope.launch {
            val error = (accounts.endSession(session.id) as? Result.Error)?.error
            if (error == null || error.code == AccountErrorCodes.SESSION_NOT_FOUND) {
                val now = mutableState.updateAndGet { state -> state.copy(sessions = state.sessions?.filter { it.id != session.id }) }
                // A list that is still on its way was asked for before the end and can contain the session.
                if (now.sessions == null && now.error == null) load()
            } else {
                messages.post(AppMessage(MessageSeverity.ERROR, error))
            }
        }
    }
}
