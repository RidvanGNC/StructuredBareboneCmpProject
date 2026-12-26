package org.structured_barebone.packages.tenant.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.structured_barebone.packages.tenant.resources.*
import org.structured_barebone.packages.tenant.runtime.TenantSessionState
import org.structured_barebone.packages.tenant.runtime.TenantSessionStore
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.LayoutSize
import org.structured_barebone.theme.LocalLayoutSize
import org.structured_barebone.theme.Spacing

/** The current organization in the screen header, with a menu of the others; nothing for a user who has only one. */
@Composable
internal fun TenantSwitcher() {
    val store: TenantSessionStore = koinInject()
    val state by store.state.collectAsStateWithLifecycle()
    val switching by store.switching.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }

    val bootstrap = (state as? TenantSessionState.Ready)?.bootstrap ?: return
    val active = bootstrap.activeTenant ?: return
    if (bootstrap.memberships.size < 2) return

    Box {
        val description = stringResource(Res.string.tenant_current, active.displayName)
        val button = Modifier.semantics { contentDescription = description }
        // A phone has no room for a name beside the title.
        if (LocalLayoutSize.current == LayoutSize.Compact) {
            IconButton(onClick = { expanded = true }, modifier = button, enabled = !switching) { OrganizationIcon() }
        } else {
            TextButton(onClick = { expanded = true }, modifier = button, enabled = !switching) {
                OrganizationIcon()
                Text(
                    active.displayName,
                    modifier = Modifier.padding(start = Spacing.sm).widthIn(max = AppLayout.headerTextMaxWidth),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            bootstrap.memberships.forEach { (tenant) ->
                val current = tenant.id == active.id
                DropdownMenuItem(
                    text = { Text(tenant.displayName) },
                    onClick = {
                        expanded = false
                        store.select(tenant.id)
                    },
                    modifier = Modifier.semantics { selected = current },
                    leadingIcon = { RadioButton(selected = current, onClick = null) },
                )
            }
        }
    }
}

@Composable
private fun OrganizationIcon() = Icon(painterResource(Res.drawable.ic_organization), contentDescription = null)
