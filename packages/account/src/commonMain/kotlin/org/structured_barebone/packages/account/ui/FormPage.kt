package org.structured_barebone.packages.account.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.structured_barebone.navigation.AppLinks
import org.structured_barebone.packages.account.resources.*
import org.structured_barebone.packages.account.viewmodel.Fields
import org.structured_barebone.packages.account.viewmodel.FormState
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.ui.AppTextField
import org.structured_barebone.ui.Form
import org.structured_barebone.ui.FormErrorLine
import org.structured_barebone.ui.MultilineTextField
import org.structured_barebone.ui.PasswordTextField
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.SubmitButton
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.fieldErrorText

/**
 * An account page with one form.
 *
 * @param intro what the page is for and what happens next.
 * @param more what stands below the button.
 */
@Composable
internal fun FormPage(
    title: StringResource,
    intro: String,
    submitLabel: StringResource,
    form: FormState,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    more: @Composable ColumnScope.() -> Unit = {},
    fields: @Composable () -> Unit,
) {
    Column {
        ScreenHeader(stringResource(title), onBack = onBack)
        ScreenBody(maxWidth = AppLayout.formMaxWidth) {
            BodyText(intro)
            Form(onSubmit) { fields() }
            form.errors.general?.let { FormErrorLine(errorText(it)) }
            SubmitButton(stringResource(submitLabel), submitting = form.submitting || form.done, onClick = onSubmit)
            more()
        }
    }
}

@Composable
internal fun BodyText(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun EmailField(form: FormState, onEdit: (String, String) -> Unit, imeAction: ImeAction = ImeAction.Next) = AppTextField(
    value = form[Fields.EMAIL],
    onValueChange = { onEdit(Fields.EMAIL, it) },
    label = stringResource(Res.string.account_email),
    error = fieldErrorText(form.errors, Fields.EMAIL),
    keyboardType = KeyboardType.Email,
    imeAction = imeAction,
    contentType = ContentType.Username + ContentType.EmailAddress,
)

/** The field for the password the user picks, always the last one of its form; [field] is its name in the request. */
@Composable
internal fun NewPasswordField(form: FormState, onEdit: (String, String) -> Unit, field: String, label: StringResource) {
    PasswordTextField(
        value = form[field],
        onValueChange = { onEdit(field, it) },
        label = stringResource(label),
        error = fieldErrorText(form.errors, field),
        imeAction = ImeAction.Done,
        contentType = ContentType.NewPassword,
    )
    // The error of the field says the same.
    if (field !in form.errors.fields) BodyText(stringResource(Res.string.account_error_password_length))
}

@Composable
internal fun CurrentPasswordField(form: FormState, onEdit: (String, String) -> Unit, imeAction: ImeAction = ImeAction.Next) =
    PasswordTextField(
        value = form[Fields.CURRENT_PASSWORD],
        onValueChange = { onEdit(Fields.CURRENT_PASSWORD, it) },
        label = stringResource(Res.string.account_current_password),
        error = fieldErrorText(form.errors, Fields.CURRENT_PASSWORD),
        imeAction = imeAction,
    )

/**
 * Takes the whole text of the message, so nobody has to pick the right parts out of it. A link with the path [link] fills
 * it in; from then on it is only here, like a pasted text. The user still presses the button.
 */
@Composable
internal fun MailedCodeField(form: FormState, onEdit: (String, String) -> Unit, link: String) {
    val links: AppLinks = koinInject()
    val opened by links.signIn.collectAsStateWithLifecycle()
    LaunchedEffect(opened) {
        opened?.takeIf { it.path == link }?.let {
            onEdit(Fields.TOKEN, it.text)
            links.takeSignInLink()
        }
    }
    MultilineTextField(
        value = form[Fields.TOKEN],
        onValueChange = { onEdit(Fields.TOKEN, it) },
        label = stringResource(Res.string.account_message_text),
        error = fieldErrorText(form.errors, Fields.TOKEN),
    )
}
