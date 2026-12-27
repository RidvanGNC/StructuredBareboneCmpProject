package org.structured_barebone.packages.device.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.structured_barebone.packages.device.data.DeviceErrorCodes
import org.structured_barebone.packages.device.data.DeviceRepository
import org.structured_barebone.packages.device.session.DeviceTexts
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.FormErrors
import org.structured_barebone.shared.model.Result
import org.structured_barebone.shared.model.TextCodes
import org.structured_barebone.shared.model.toFormErrors

/** The fields of the form, by their names in the request. */
internal object PairingFields {
    const val NAME = "name"
    const val CODE = "pairingCode"
}

/** @property code a secret, in memory only and gone once the server has accepted it. */
internal data class PairingState(
    val name: String,
    val code: String = "",
    val errors: FormErrors = FormErrors(),
    val submitting: Boolean = false,
) {
    override fun toString() = "PairingState"
}

/** On success the session opens and the app shell takes the screen away. */
internal class PairingViewModel(defaultName: String, private val devices: DeviceRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(PairingState(defaultName.take(MAX_NAME_LENGTH)))
    val state: StateFlow<PairingState> = mutableState.asStateFlow()

    fun editName(name: String) = mutableState.update { it.copy(name = name, errors = it.errors.edited(PairingFields.NAME)) }

    fun editCode(code: String) = mutableState.update { it.copy(code = code, errors = it.errors.edited(PairingFields.CODE)) }

    /** A code copied out of a message or a terminal can bring line breaks along. */
    fun pair() = register(state.value.code.filterNot { it.isWhitespace() })

    /** Starts a new group; what is in the code field does not matter. */
    fun startWithoutCode() = register(code = null)

    private fun register(code: String?) {
        val name = state.value.name
        if (state.value.submitting) return
        val problems = buildMap {
            if (name.isBlank()) put(PairingFields.NAME, CodedText(TextCodes.FIELD_REQUIRED))
            // The rule of the backend, checked here to save one of the few attempts it allows.
            if (name.trim().length > MAX_NAME_LENGTH) put(PairingFields.NAME, CodedText(DeviceTexts.NAME_LENGTH))
            if (code?.isEmpty() == true) put(PairingFields.CODE, CodedText(TextCodes.FIELD_REQUIRED))
        }
        mutableState.update { it.copy(errors = FormErrors(problems), submitting = problems.isEmpty()) }
        if (problems.isNotEmpty()) return
        viewModelScope.launch {
            when (val result = devices.register(name, code)) {
                is Result.Success -> mutableState.update { it.copy(code = "", submitting = false) }
                is Result.Error -> mutableState.update { it.copy(submitting = false, errors = result.error.toErrors()) }
            }
        }
    }

    private fun AppError.toErrors(): FormErrors =
        if (code == DeviceErrorCodes.INVALID_CODE) {
            FormErrors(mapOf(PairingFields.CODE to CodedText(DeviceErrorCodes.INVALID_CODE)))
        } else {
            toFormErrors(PairingFields.NAME, PairingFields.CODE)
        }

    private companion object {
        const val MAX_NAME_LENGTH = 100
    }
}
