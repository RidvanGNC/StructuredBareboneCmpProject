package org.structured_barebone.packages.device.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.navigation.AppNavigator
import org.structured_barebone.packages.device.DevicesPage
import org.structured_barebone.packages.device.data.Device
import org.structured_barebone.packages.device.data.PairingCode
import org.structured_barebone.packages.device.resources.*
import org.structured_barebone.packages.device.secretClipEntry
import org.structured_barebone.packages.device.viewmodel.DevicesState
import org.structured_barebone.packages.device.viewmodel.DevicesViewModel
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.BodyText
import org.structured_barebone.ui.ConfirmDialog
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.LoadingIndicator
import org.structured_barebone.ui.RowDivider
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.SectionHeader
import org.structured_barebone.ui.StateMessage
import org.structured_barebone.ui.StatusBadge
import org.structured_barebone.ui.SubmitButton
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.relativeTime
import org.structured_barebone.ui.rememberValueFormatter
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import org.structured_barebone.ui.resources.Res as UiRes

/** The section on the profile page, right above "Sign out", whose meaning it explains. */
@Composable
internal fun DeviceSection(navigator: AppNavigator) {
    val user by koinInject<CurrentUser>().state.collectAsStateWithLifecycle()
    if (!koinInject<AppConfig>().hasBackend || user.sessionId == null) return

    Column {
        SectionHeader(stringResource(Res.string.device_section))
        SectionCard { ListRow(stringResource(Res.string.device_list_title), onClick = { navigator.open(DevicesPage) }) }
        BodyText(stringResource(Res.string.device_sign_out_text), Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm))
    }
}

@Composable
internal fun DevicesScreen(onBack: () -> Unit) {
    val model: DevicesViewModel = koinViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<Device?>(null) }

    Column {
        ScreenHeader(
            stringResource(Res.string.device_list_title),
            onBack = onBack,
            actions = {
                IconButton(onClick = model::load) {
                    Icon(painterResource(UiRes.drawable.ic_refresh), contentDescription = stringResource(UiRes.string.action_refresh))
                }
            },
        )
        ScreenBody {
            Column {
                SectionHeader(stringResource(Res.string.device_add_title))
                SectionCard { AddDevice(state, onCreate = model::createCode, onCopied = model::codeCopied) }
            }
            DeviceList(state, onRetry = model::load, onRemove = { removing = it })
        }
    }

    removing?.let { device ->
        ConfirmDialog(
            title = stringResource(Res.string.device_remove_title),
            message = stringResource(Res.string.device_remove_text, device.name),
            confirmLabel = stringResource(Res.string.device_remove),
            onConfirm = {
                removing = null
                model.remove(device)
            },
            onDismiss = { removing = null },
        )
    }
}

@Composable
private fun AddDevice(state: DevicesState, onCreate: () -> Unit, onCopied: (done: Boolean) -> Unit) {
    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        BodyText(stringResource(Res.string.device_add_text))
        state.code?.let { CodeToPassOn(it, onCopied) }
        SubmitButton(
            stringResource(if (state.code == null) Res.string.device_code_create else Res.string.device_code_create_another),
            submitting = state.creating,
            onClick = onCreate,
        )
    }
}

@Composable
private fun ColumnScope.CodeToPassOn(code: PairingCode, onCopied: (done: Boolean) -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    SelectionContainer { Text(code.code, style = MaterialTheme.typography.titleMedium) }
    BodyText(stringResource(Res.string.device_code_valid, rememberValueFormatter().dateTime(code.expiresAt)))
    TextButton(
        onClick = {
            scope.launch {
                val copied = try {
                    clipboard.setClipEntry(secretClipEntry(code.code))
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // On Windows, for example, while another program holds the clipboard.
                    false
                }
                onCopied(copied)
            }
        },
    ) { Text(stringResource(Res.string.device_code_copy)) }
}

@Composable
private fun DeviceList(state: DevicesState, onRetry: () -> Unit, onRemove: (Device) -> Unit) {
    val error = state.error
    val devices = state.devices
    when {
        error != null -> StateMessage(errorText(error), onAction = onRetry)
        devices == null -> LoadingIndicator()
        else -> Column {
            SectionHeader(stringResource(Res.string.device_list_title))
            SectionCard {
                devices.forEachIndexed { index, device ->
                    if (index > 0) RowDivider()
                    DeviceRow(device, onRemove = { onRemove(device) })
                }
            }
            BodyText(stringResource(Res.string.device_list_text), Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm))
        }
    }
}

/** This device is removed with "Sign out" on the profile page. */
@Composable
private fun DeviceRow(device: Device, onRemove: () -> Unit) = ListRow(
    title = device.name,
    subtitle = device.lastSeenAt?.let { stringResource(Res.string.device_last_seen, relativeTime(it)) }
        ?: stringResource(Res.string.device_registered, relativeTime(device.registeredAt)),
    trailing = {
        if (device.isCurrent) {
            StatusBadge(stringResource(Res.string.device_current))
        } else {
            TextButton(onClick = onRemove) { Text(stringResource(Res.string.device_remove)) }
        }
    },
)
