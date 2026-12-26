package org.structured_barebone.packages.account.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.structured_barebone.packages.account.data.AccountErrorCodes
import org.structured_barebone.packages.account.session.AccountTexts
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.FormErrors
import org.structured_barebone.shared.model.Result
import org.structured_barebone.shared.model.TextCodes
import org.structured_barebone.shared.model.toFormErrors

/** The fields of the account forms, by their names in the requests. */
internal object Fields {
    const val EMAIL = "email"
    const val PASSWORD = "password"
    const val CURRENT_PASSWORD = "currentPassword"
    const val NEW_PASSWORD = "newPassword"

    /** Holds whatever the user pasted; `MailedCode` reads it. */
    const val TOKEN = "token"
}

/**
 * State of a form.
 *
 * @property done the server has accepted the form. Of the values only the address is left then, the others are secrets.
 */
internal data class FormState(
    private val values: Map<String, String> = emptyMap(),
    val errors: FormErrors = FormErrors(),
    val submitting: Boolean = false,
    val done: Boolean = false,
) {
    operator fun get(field: String): String = values[field].orEmpty()

    fun with(field: String, value: String) = copy(values = values + (field to value), errors = errors.edited(field))

    fun accepted() = FormState(values.filterKeys { it == Fields.EMAIL }, done = true)
}

/** A form that sends one request. What the user typed lives in memory only, as long as the page is open. */
internal abstract class FormViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(FormState())
    val state: StateFlow<FormState> = mutableState.asStateFlow()

    /** All of them must be filled in. */
    protected abstract val fields: List<String>

    /** What is wrong with a complete form, by field. */
    protected open fun check(form: FormState): Map<String, CodedText> = emptyMap()

    protected abstract suspend fun send(form: FormState): Result<Unit>

    protected open fun onAccepted() {}

    fun edit(field: String, value: String) = mutableState.update { it.with(field, value) }

    fun submit() {
        val form = mutableState.value
        if (form.submitting || form.done) return
        val missing = fields.filter { form[it].isEmpty() }.associateWith { CodedText(TextCodes.FIELD_REQUIRED) }
        val problems = check(form) + missing
        mutableState.update { it.copy(errors = FormErrors(problems), submitting = problems.isEmpty()) }
        if (problems.isNotEmpty()) return
        viewModelScope.launch {
            when (val result = send(form)) {
                is Result.Success -> {
                    mutableState.update { it.accepted() }
                    onAccepted()
                }
                is Result.Error -> mutableState.update { it.copy(submitting = false, errors = result.error.toErrors()) }
            }
        }
    }

    /** A code that names the reason belongs to a field and says more than the field list of the same answer. */
    private fun AppError.toErrors(): FormErrors {
        val field = when (code) {
            AccountErrorCodes.DISPOSABLE_EMAIL -> Fields.EMAIL
            AccountErrorCodes.INVALID_TOKEN -> Fields.TOKEN
            AccountErrorCodes.CURRENT_PASSWORD_INVALID -> Fields.CURRENT_PASSWORD
            else -> null
        }
        return if (field in fields) FormErrors(mapOf(field!! to CodedText(code!!))) else toFormErrors(*fields.toTypedArray())
    }

    /** The rule of the backend, checked here to save a request; the server decides. */
    protected fun checkNewPassword(form: FormState, field: String): Map<String, CodedText> =
        if (form[field].length in 12..128) emptyMap() else mapOf(field to CodedText(AccountTexts.PASSWORD_LENGTH))
}
