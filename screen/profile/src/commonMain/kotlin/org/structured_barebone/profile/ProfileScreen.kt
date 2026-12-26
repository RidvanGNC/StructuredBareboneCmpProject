package org.structured_barebone.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.profile.resources.*
import org.structured_barebone.shared.model.AppLanguage
import org.structured_barebone.shared.model.ThemeMode
import org.structured_barebone.shared.model.languageChangeNeedsRestart
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.AvatarCircle
import org.structured_barebone.ui.ChoiceRow
import org.structured_barebone.ui.ConfirmDialog
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.LoadingIndicator
import org.structured_barebone.ui.RowDivider
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.SectionHeader
import org.structured_barebone.ui.StateMessage
import org.structured_barebone.ui.labelResource
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.action_sign_in
import org.structured_barebone.ui.resources.ic_refresh
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.viewmodel.AppearanceViewModel
import org.structured_barebone.viewmodel.LanguageViewModel
import org.structured_barebone.viewmodel.ProfileViewModel

/**
 * Account, appearance and language settings in grouped lists.
 *
 * @param onSignOut called after the user confirmed signing out; the app shell owns the session.
 * @param onSignIn called when a guest wants to sign in.
 * @param sections more sections above the sign-out row; the app fills it with the profile sections of the features.
 */
@Composable
fun ProfileScreen(onSignOut: () -> Unit, onSignIn: () -> Unit, sections: @Composable () -> Unit = {}) {
    val profileViewModel: ProfileViewModel = koinViewModel()
    val appearanceViewModel: AppearanceViewModel = koinViewModel()
    val languageViewModel: LanguageViewModel = koinViewModel()
    val profileState by profileViewModel.state.collectAsStateWithLifecycle()
    val themeMode by appearanceViewModel.themeMode.collectAsStateWithLifecycle()
    val language by languageViewModel.language.collectAsStateWithLifecycle()
    var confirmSignOut by remember { mutableStateOf(false) }

    Column {
        ScreenHeader(
            stringResource(Res.string.profile_title),
            actions = { (profileState as? ProfileViewModel.UiState.Success)?.let { RefreshButton(!it.refreshing, profileViewModel::refresh) } },
        )
        ScreenBody {
            when (val current = profileState) {
                ProfileViewModel.UiState.Loading -> LoadingIndicator()
                ProfileViewModel.UiState.NoAccount -> Note(stringResource(Res.string.profile_no_account))
                ProfileViewModel.UiState.Guest -> {
                    Note(stringResource(Res.string.profile_guest))
                    Button(onClick = onSignIn) { Text(stringResource(UiRes.string.action_sign_in)) }
                }
                is ProfileViewModel.UiState.Success -> AccountSection(current.profile)
                is ProfileViewModel.UiState.Error -> StateMessage(
                    title = errorText(current.error),
                    onAction = profileViewModel::refresh,
                )
            }

            Column {
                SectionHeader(stringResource(Res.string.profile_section_appearance))
                SectionCard(Modifier.selectableGroup()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        if (index > 0) RowDivider()
                        ChoiceRow(stringResource(mode.labelResource()), mode == themeMode) { appearanceViewModel.select(mode) }
                    }
                }
            }

            Column {
                SectionHeader(stringResource(Res.string.profile_section_language))
                SectionCard(Modifier.selectableGroup()) {
                    AppLanguage.entries.forEachIndexed { index, option ->
                        if (index > 0) RowDivider()
                        ChoiceRow(stringResource(option.labelResource()), option == language) { languageViewModel.select(option) }
                    }
                }
                if (languageChangeNeedsRestart) {
                    Text(
                        stringResource(Res.string.profile_language_restart),
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            sections()

            // Also without a loaded profile: a user who is offline, or whose server is silent, can still leave.
            if (profileState != ProfileViewModel.UiState.NoAccount && profileState != ProfileViewModel.UiState.Guest) {
                SectionCard {
                    ListRow(title = stringResource(Res.string.profile_sign_out), onClick = { confirmSignOut = true })
                }
            }
        }
    }

    if (confirmSignOut) {
        ConfirmDialog(
            title = stringResource(Res.string.profile_sign_out_title),
            message = stringResource(Res.string.profile_sign_out_message),
            confirmLabel = stringResource(Res.string.profile_sign_out),
            onConfirm = {
                confirmSignOut = false
                onSignOut()
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Loads the account again, for example after an administrator changed the permissions. */
@Composable
private fun RefreshButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(UiRes.drawable.ic_refresh), contentDescription = stringResource(UiRes.string.action_refresh))
    }
}

@Composable
private fun AccountSection(profile: UserProfile) {
    val name = profile.displayName?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.profile_unnamed)
    Column {
        SectionHeader(stringResource(Res.string.profile_section_account))
        SectionCard {
            ListRow(
                title = name,
                subtitle = profile.email.ifBlank { null },
                leading = { AvatarCircle(initials = name.take(INITIALS_LENGTH)) },
            )
        }
    }
}

private const val INITIALS_LENGTH = 1
