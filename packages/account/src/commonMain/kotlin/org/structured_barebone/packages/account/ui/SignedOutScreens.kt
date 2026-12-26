package org.structured_barebone.packages.account.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.structured_barebone.packages.account.AccountLinks
import org.structured_barebone.packages.account.resources.*
import org.structured_barebone.packages.account.viewmodel.ConfirmEmailViewModel
import org.structured_barebone.packages.account.viewmodel.Fields
import org.structured_barebone.packages.account.viewmodel.ForgotPasswordViewModel
import org.structured_barebone.packages.account.viewmodel.RegisterViewModel
import org.structured_barebone.packages.account.viewmodel.ResetPasswordViewModel

/** @param onRegistered gets the address. The server says the same for a known and an unknown one, and so does the app. */
@Composable
internal fun RegisterScreen(email: String, onRegistered: (email: String) -> Unit, onBack: () -> Unit) {
    val model: RegisterViewModel = koinViewModel { parametersOf(email) }
    val form by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(form.done) { if (form.done) onRegistered(form[Fields.EMAIL]) }

    FormPage(
        title = Res.string.account_register_title,
        intro = stringResource(Res.string.account_register_text),
        submitLabel = Res.string.account_register_submit,
        form = form,
        onSubmit = model::submit,
        onBack = onBack,
    ) {
        EmailField(form, model::edit)
        NewPasswordField(form, model::edit, Fields.PASSWORD, Res.string.account_password)
    }
}

/**
 * For everybody who has to confirm an address: after registering, after a sign-in the server refused for that reason, and
 * from a link.
 *
 * @param email empty from a link, which does not say it. A new message can then only be had by signing in again.
 */
@Composable
internal fun ConfirmEmailScreen(email: String, onConfirmed: () -> Unit, onBack: () -> Unit) {
    val model: ConfirmEmailViewModel = koinViewModel { parametersOf(email) }
    val form by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(form.done) { if (form.done) onConfirmed() }

    FormPage(
        title = Res.string.account_confirm_title,
        intro = if (email.isEmpty()) stringResource(Res.string.account_confirm_link_text) else stringResource(Res.string.account_confirm_text, email),
        submitLabel = Res.string.account_confirm_submit,
        form = form,
        onSubmit = model::submit,
        onBack = onBack,
        more = {
            if (email.isNotEmpty()) TextButton(onClick = model::resend) { Text(stringResource(Res.string.account_new_message)) }
        },
    ) {
        MailedCodeField(form, model::edit, link = AccountLinks.CONFIRM_EMAIL)
    }
}

/** @param onContinue gets the address; called after a message was requested or when the user already has one. */
@Composable
internal fun ForgotPasswordScreen(email: String, onContinue: (email: String) -> Unit, onBack: () -> Unit) {
    val model: ForgotPasswordViewModel = koinViewModel { parametersOf(email) }
    val form by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(form.done) { if (form.done) onContinue(form[Fields.EMAIL]) }

    FormPage(
        title = Res.string.account_forgot_title,
        intro = stringResource(Res.string.account_forgot_text),
        submitLabel = Res.string.account_forgot_submit,
        form = form,
        onSubmit = model::submit,
        onBack = onBack,
        more = { TextButton(onClick = { onContinue(form[Fields.EMAIL]) }) { Text(stringResource(Res.string.account_have_message)) } },
    ) {
        EmailField(form, model::edit, ImeAction.Done)
    }
}

@Composable
internal fun ResetPasswordScreen(onNewMessage: () -> Unit, onReset: () -> Unit, onBack: () -> Unit) {
    val model: ResetPasswordViewModel = koinViewModel()
    val form by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(form.done) { if (form.done) onReset() }

    FormPage(
        title = Res.string.account_reset_title,
        intro = stringResource(Res.string.account_reset_text),
        submitLabel = Res.string.account_password_submit,
        form = form,
        onSubmit = model::submit,
        onBack = onBack,
        more = { TextButton(onClick = onNewMessage) { Text(stringResource(Res.string.account_new_message)) } },
    ) {
        MailedCodeField(form, model::edit, link = AccountLinks.RESET_PASSWORD)
        NewPasswordField(form, model::edit, Fields.NEW_PASSWORD, Res.string.account_new_password)
    }
}
