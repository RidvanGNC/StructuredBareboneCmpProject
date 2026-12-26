package org.structured_barebone.login

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.data.implementation.SampleAccount
import org.structured_barebone.login.resources.*
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.RowDivider
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.SectionHeader

/** The made-up accounts of the local mode with their passwords; a tap fills the form. */
@Composable
internal fun SampleAccountList(accounts: List<SampleAccount>, onSelect: (SampleAccount) -> Unit) {
    Column {
        SectionHeader(stringResource(Res.string.login_sample_title))
        SectionCard {
            accounts.forEachIndexed { index, account ->
                if (index > 0) RowDivider()
                ListRow(
                    title = account.profile.email,
                    subtitle = stringResource(Res.string.login_sample_password, account.password),
                    onClick = { onSelect(account) },
                )
            }
        }
        Text(
            stringResource(Res.string.login_sample_note),
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
