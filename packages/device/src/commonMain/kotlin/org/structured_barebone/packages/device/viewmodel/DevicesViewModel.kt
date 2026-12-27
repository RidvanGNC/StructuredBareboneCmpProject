package org.structured_barebone.packages.device.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import org.structured_barebone.packages.device.data.Device
import org.structured_barebone.packages.device.data.DeviceErrorCodes
import org.structured_barebone.packages.device.data.DeviceRepository
import org.structured_barebone.packages.device.data.PairingCode
import org.structured_barebone.packages.device.session.DeviceTexts
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.Result

/**
 * @property devices null until they are loaded.
 * @property code the code this page has created; it goes with the page.
 */
internal data class DevicesState(
    val devices: List<Device>? = null,
    val error: AppError? = null,
    val code: PairingCode? = null,
    val creating: Boolean = false,
)

internal class DevicesViewModel(private val repository: DeviceRepository, private val messages: AppMessages) : ViewModel() {
    private val mutableState = MutableStateFlow(DevicesState())
    val state: StateFlow<DevicesState> = mutableState.asStateFlow()

    private var loading: Job? = null

    init {
        load()
    }

    /** Also shows a device that has just used the code, which stays on the page. */
    fun load() {
        loading?.cancel()
        mutableState.update { it.copy(devices = null, error = null) }
        loading = viewModelScope.launch {
            when (val result = repository.devices()) {
                is Result.Success -> mutableState.update { it.copy(devices = result.data) }
                is Result.Error -> mutableState.update { it.copy(error = result.error) }
            }
        }
    }

    fun createCode() {
        if (state.value.creating) return
        mutableState.update { it.copy(creating = true) }
        viewModelScope.launch {
            val result = repository.createPairingCode()
            mutableState.update { it.copy(creating = false, code = (result as? Result.Success)?.data ?: it.code) }
            if (result is Result.Error) report(result.error)
        }
    }

    fun codeCopied(done: Boolean) = messages.post(
        if (done) AppMessage.success(DeviceTexts.CODE_COPIED) else AppMessage(MessageSeverity.ERROR, CodedText(DeviceTexts.CODE_NOT_COPIED)),
    )

    /** A device the server no longer knows is gone too. */
    fun remove(device: Device) {
        viewModelScope.launch {
            val error = (repository.remove(device.id) as? Result.Error)?.error
            if (error == null || error.code == DeviceErrorCodes.DEVICE_NOT_FOUND) {
                // The server has made the open code invalid with it.
                val now = mutableState.updateAndGet { state -> state.copy(devices = state.devices?.filter { it.id != device.id }, code = null) }
                // A list that is still on its way was asked for before the removal and can contain the device.
                if (now.devices == null && now.error == null) load()
            } else {
                report(error)
            }
        }
    }

    /** A refused key has ended the session, which says so itself. */
    private fun report(error: AppError) {
        if (error.code != DeviceErrorCodes.INVALID_KEY) messages.post(AppMessage(MessageSeverity.ERROR, error))
    }
}
