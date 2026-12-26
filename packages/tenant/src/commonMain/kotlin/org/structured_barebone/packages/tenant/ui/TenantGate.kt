package org.structured_barebone.packages.tenant.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.packages.tenant.model.TenantBootstrap
import org.structured_barebone.packages.tenant.resources.*
import org.structured_barebone.packages.tenant.runtime.TenantSessionState
import org.structured_barebone.packages.tenant.runtime.TenantSessionStore
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.LoadingIndicator
import org.structured_barebone.ui.RowDivider
import org.structured_barebone.ui.SafeArea
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.StateMessage
import org.structured_barebone.ui.errorText

/** Shows [pages] once the tenant [scope] they are built for is open, and until then what is missing. */
@Composable
internal fun TenantGate(store: TenantSessionStore, scope: String?, pages: @Composable () -> Unit) {
    val state by store.state.collectAsStateWithLifecycle()
    val open by store.openTenant.collectAsStateWithLifecycle()

    if (scope != null) {
        if (open?.tenantId == scope) return pages()
        LaunchedEffect(scope) { store.open(scope) }
        return LoadingIndicator()
    }
    when (val current = state) {
        TenantSessionState.Idle -> {
            LaunchedEffect(Unit) { store.load() }
            LoadingIndicator()
        }
        TenantSessionState.Loading -> LoadingIndicator()
        is TenantSessionState.Error -> WithSignOut { StateMessage(errorText(current.error), onAction = store::load) }
        is TenantSessionState.Ready -> when {
            current.bootstrap.activeTenant != null -> LoadingIndicator()
            current.bootstrap.memberships.isEmpty() -> WithSignOut {
                StateMessage(
                    title = stringResource(Res.string.tenant_none_title),
                    message = stringResource(Res.string.tenant_none_message),
                    actionLabel = stringResource(Res.string.tenant_check_again),
                    onAction = store::load,
                )
            }
            else -> TenantChooser(store, current.bootstrap)
        }
    }
}

@Composable
private fun TenantChooser(store: TenantSessionStore, bootstrap: TenantBootstrap) {
    val switching by store.switching.collectAsStateWithLifecycle()
    ScreenBody(maxWidth = AppLayout.formMaxWidth) {
        Text(
            stringResource(Res.string.tenant_choose_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(Res.string.tenant_choose_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SectionCard {
            bootstrap.memberships.forEachIndexed { index, (tenant) ->
                if (index > 0) RowDivider()
                ListRow(tenant.displayName, onClick = { store.select(tenant.id) }.takeUnless { switching })
            }
        }
        SignOutButton(Modifier.align(Alignment.CenterHorizontally))
    }
}

/** A user who cannot get in can still leave. */
@Composable
private fun WithSignOut(content: @Composable () -> Unit) = SafeArea {
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.weight(1f)) { content() }
        SignOutButton(Modifier.padding(Spacing.lg))
    }
}

@Composable
private fun SignOutButton(modifier: Modifier) {
    val session: SessionManager = koinInject()
    TextButton(onClick = session::signOut, modifier = modifier) { Text(stringResource(Res.string.tenant_sign_out)) }
}
