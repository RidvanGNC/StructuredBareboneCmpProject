package org.structured_barebone.login

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.structured_barebone.login.resources.*
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.FormErrors
import org.structured_barebone.shared.model.TextCodes
import org.structured_barebone.shared.model.toFormErrors
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.ui.AppTextField
import org.structured_barebone.ui.Form
import org.structured_barebone.ui.FormErrorLine
import org.structured_barebone.ui.PasswordTextField
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.SubmitButton
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.fieldErrorText
import org.structured_barebone.viewmodel.LoginUiState
import org.structured_barebone.viewmodel.LoginViewModel

/**
 * Email and password sign-in. On success the session opens and the app shell replaces this screen. A package that adds
 * pages around it shows it from its own [SignInContent].
 *
 * @param links shown below the form, for example ways to other pages; gets the address typed so far.
 * @param onRefused gets the error code of a refused sign-in and the address. True means that the caller has left for a
 * page of its own about it: the form then forgets the password and the error.
 */
@Composable
fun LoginScreen(
    links: @Composable (email: String) -> Unit = {},
    onRefused: (code: String, email: String) -> Boolean = { _, _ -> false },
) {
    val viewModel: LoginViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errors = state.formErrors()

    LaunchedEffect(state.error) {
        val code = state.error?.code
        if (code != null && onRefused(code, state.email)) viewModel.forgetRefusal()
    }

    ScreenBody(maxWidth = AppLayout.formMaxWidth) {
        Text(
            stringResource(Res.string.login_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(Res.string.login_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // The fields stay enabled while the request runs: a disabled field loses the focus, and with it the keyboard.
        Form(onSubmit = viewModel::submit) {
            AppTextField(
                value = state.email,
                onValueChange = viewModel::onEmailChange,
                label = stringResource(Res.string.login_email),
                error = fieldErrorText(errors, EMAIL),
                keyboardType = KeyboardType.Email,
                contentType = ContentType.Username + ContentType.EmailAddress,
            )
            PasswordTextField(
                value = state.password,
                onValueChange = viewModel::onPasswordChange,
                label = stringResource(Res.string.login_password),
                error = fieldErrorText(errors, PASSWORD),
                imeAction = ImeAction.Done,
            )
        }
        errors.general?.let { FormErrorLine(signInErrorText(it)) }
        SubmitButton(stringResource(Res.string.login_submit), state.submitting, onClick = viewModel::submit)
        links(state.email)
        if (viewModel.sampleAccounts.isNotEmpty()) SampleAccountList(viewModel.sampleAccounts, viewModel::useSampleAccount)
    }
}

/** What the form shows: the fields the user left empty, or what the server refused. */
private fun LoginUiState.formErrors(): FormErrors {
    val required = CodedText(TextCodes.FIELD_REQUIRED)
    val missing = buildMap {
        if (emailMissing) put(EMAIL, required)
        if (passwordMissing) put(PASSWORD, required)
    }
    return if (missing.isEmpty()) error?.toFormErrors(EMAIL, PASSWORD) ?: FormErrors() else FormErrors(missing)
}

/**
 * Blames the password only when the server does. Any other 401 is no expired session either: nobody is signed in yet,
 * and a server answers like that when it does not know the address.
 */
@Composable
private fun signInErrorText(error: AppError): String = when {
    error.code == ErrorCodes.INVALID_CREDENTIALS -> stringResource(Res.string.login_invalid_credentials)
    error.kind == ErrorKind.UNAUTHORIZED -> stringResource(Res.string.login_not_accepted)
    else -> errorText(error)
}

/** The field names of the sign-in request. */
private const val EMAIL = "email"
private const val PASSWORD = "password"
