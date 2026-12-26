package org.structured_barebone.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.theme.LocalExtendedColors
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.resources.Res
import org.structured_barebone.ui.resources.action_load_current

/**
 * Shown in a form or detail screen when saving failed with [ErrorKind.VERSION_CONFLICT]: someone else changed the
 * record first. [onLoadCurrent] reads the record again; what the user typed stays the screen's decision.
 *
 * @param loading the record is being read, so the button waits.
 */
@Composable
fun VersionConflictCard(onLoadCurrent: () -> Unit, modifier: Modifier = Modifier, loading: Boolean = false) {
    val colors = CardDefaults.cardColors(
        containerColor = LocalExtendedColors.current.warningContainer,
        contentColor = LocalExtendedColors.current.onWarningContainer,
    )
    Card(modifier = modifier.fillMaxWidth(), colors = colors) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text(
                stringResource(ErrorKind.VERSION_CONFLICT.messageResource()),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onLoadCurrent, enabled = !loading) { Text(stringResource(Res.string.action_load_current)) }
        }
    }
}
