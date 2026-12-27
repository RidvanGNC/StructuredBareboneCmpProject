package org.structured_barebone.packages.device.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.login.LoginScreen
import org.structured_barebone.packages.device.DeviceOptions
import org.structured_barebone.packages.device.resources.*
import org.structured_barebone.packages.device.viewmodel.PairingFields
import org.structured_barebone.packages.device.viewmodel.PairingViewModel
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.ui.AppTextField
import org.structured_barebone.ui.Form
import org.structured_barebone.ui.FormErrorLine
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.SubmitButton
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.fieldErrorText

/** In place of the sign-in form. The sample accounts have no server that could register a device; with them the form stays. */
@Composable
internal fun DeviceSignIn(options: DeviceOptions) {
    if (koinInject<AppConfig>().hasBackend) PairingScreen(options.openRegistration) else LoginScreen()
}

@Composable
private fun PairingScreen(openRegistration: Boolean) {
    val model: PairingViewModel = koinViewModel()
    val state by model.state.collectAsStateWithLifecycle()

    ScreenBody(maxWidth = AppLayout.formMaxWidth) {
        Text(
            stringResource(Res.string.device_pair_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        BodyText(stringResource(Res.string.device_pair_text))
        Form(onSubmit = model::pair) {
            AppTextField(
                value = state.name,
                onValueChange = model::editName,
                label = stringResource(Res.string.device_name),
                error = fieldErrorText(state.errors, PairingFields.NAME),
            )
            AppTextField(
                value = state.code,
                onValueChange = model::editCode,
                label = stringResource(Res.string.device_code),
                error = fieldErrorText(state.errors, PairingFields.CODE),
                // Keyboards do not learn what is typed into such a field.
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            )
        }
        state.errors.general?.let { FormErrorLine(errorText(it)) }
        SubmitButton(stringResource(Res.string.device_pair_submit), state.submitting, onClick = model::pair)
        if (openRegistration) {
            BodyText(stringResource(Res.string.device_open_text))
            OutlinedButton(onClick = model::startWithoutCode, enabled = !state.submitting) {
                Text(stringResource(Res.string.device_open_submit))
            }
        }
    }
}

@Composable
internal fun BodyText(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier = modifier,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
