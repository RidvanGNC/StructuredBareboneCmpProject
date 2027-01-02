package org.structured_barebone.packages.account.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.navigation.AppNavigator
import org.structured_barebone.packages.account.AccountOptions
import org.structured_barebone.packages.account.ChangePasswordPage
import org.structured_barebone.packages.account.DeleteAccountPage
import org.structured_barebone.packages.account.SessionsPage
import org.structured_barebone.packages.account.data.AccountSession
import org.structured_barebone.packages.account.resources.*
import org.structured_barebone.packages.account.viewmodel.ChangePasswordViewModel
import org.structured_barebone.packages.account.viewmodel.DeleteAccountViewModel
import org.structured_barebone.packages.account.viewmodel.Fields
import org.structured_barebone.packages.account.viewmodel.SessionsViewModel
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
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.relativeTime
import org.structured_barebone.ui.rememberValueFormatter

/** The section on the profile page. A guest and the sample accounts have no account on a server, so they do not see it. */
@Composable
internal fun AccountSection(options: AccountOptions, navigator: AppNavigator) {
    val user by koinInject<CurrentUser>().state.collectAsStateWithLifecycle()
    if (!koinInject<AppConfig>().hasBackend || user.sessionId == null) return

    Column {
        SectionHeader(stringResource(Res.string.account_section))
        SectionCard {
            ListRow(stringResource(Res.string.account_change_password), onClick = { navigator.open(ChangePasswordPage) })
            RowDivider()
            ListRow(stringResource(Res.string.account_sessions), onClick = { navigator.open(SessionsPage) })
            if (options.deletion) {
                RowDivider()
                ListRow(stringResource(Res.string.account_delete), onClick = { navigator.open(DeleteAccountPage) })
            }
        }
    }
}

@Composable
internal fun ChangePasswordScreen(onBack: () -> Unit) {
    val model: ChangePasswordViewModel = koinViewModel()
    val form by model.state.collectAsStateWithLifecycle()

    FormPage(
        title = Res.string.account_change_password,
        intro = stringResource(Res.string.account_change_password_text),
        submitLabel = Res.string.account_password_submit,
        form = form,
        onSubmit = model::submit,
        onBack = onBack,
    ) {
        CurrentPasswordField(form, model::edit)
        NewPasswordField(form, model::edit, Fields.NEW_PASSWORD, Res.string.account_new_password)
    }
}

@Composable
internal fun DeleteAccountScreen(onBack: () -> Unit) {
    val model: DeleteAccountViewModel = koinViewModel()
    val form by model.state.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }

    FormPage(
        title = Res.string.account_delete,
        intro = stringResource(Res.string.account_delete_text),
        submitLabel = Res.string.account_delete,
        form = form,
        // An empty form has nothing to confirm: submitting it marks the field.
        onSubmit = { if (form[Fields.CURRENT_PASSWORD].isEmpty()) model.submit() else confirming = true },
        onBack = onBack,
    ) {
        CurrentPasswordField(form, model::edit, ImeAction.Done)
    }

    if (confirming) {
        ConfirmDialog(
            title = stringResource(Res.string.account_delete_confirm_title),
            message = stringResource(Res.string.account_delete_confirm_text),
            confirmLabel = stringResource(Res.string.account_delete),
            onConfirm = {
                confirming = false
                model.submit()
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
internal fun SessionsScreen(onBack: () -> Unit) {
    val model: SessionsViewModel = koinViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    var ending by remember { mutableStateOf<AccountSession?>(null) }
    val sessions = state.sessions
    val error = state.error

    Column {
        ScreenHeader(stringResource(Res.string.account_sessions), onBack = onBack)
        when {
            error != null -> StateMessage(errorText(error), onAction = model::load)
            sessions == null -> LoadingIndicator()
            sessions.isEmpty() -> StateMessage(stringResource(Res.string.account_sessions_empty))
            else -> ScreenBody {
                BodyText(stringResource(Res.string.account_sessions_text))
                SectionCard {
                    sessions.forEachIndexed { index, session ->
                        if (index > 0) RowDivider()
                        SessionRow(session, onEnd = { ending = session })
                    }
                }
            }
        }
    }

    ending?.let { session ->
        ConfirmDialog(
            title = stringResource(Res.string.account_session_end_title),
            message = stringResource(Res.string.account_session_end_text),
            confirmLabel = stringResource(Res.string.account_session_end),
            onConfirm = {
                ending = null
                model.end(session)
            },
            onDismiss = { ending = null },
        )
    }
}

/** The session of this device, once the server names it, ends with "Sign out" on the profile page. */
@Composable
private fun SessionRow(session: AccountSession, onEnd: () -> Unit) = ListRow(
    title = stringResource(Res.string.account_session_active, relativeTime(session.lastActiveAt)),
    // The time tells the sessions apart, so a large font must not cut it off.
    titleMaxLines = Int.MAX_VALUE,
    subtitle = stringResource(Res.string.account_session_expires, rememberValueFormatter().date(session.expiresAt)),
    trailing = {
        if (session.current) {
            StatusBadge(stringResource(Res.string.account_session_current))
        } else {
            TextButton(onClick = onEnd) { Text(stringResource(Res.string.account_session_end)) }
        }
    },
)
