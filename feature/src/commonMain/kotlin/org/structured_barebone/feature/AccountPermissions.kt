package org.structured_barebone.feature

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser

/**
 * The permissions in the profile of the signed-in user. Until the server has named them, and for a guest, the user holds
 * none. An app without accounts has nobody who could hold or lack a permission, so a declared one hides nothing there.
 */
class AccountPermissions(private val config: AppConfig, private val user: CurrentUser) : UserPermissions {
    override val changes: Flow<Unit> = user.state.map { it.profile?.permissions }.distinctUntilChanged().map { }
    override val loading: Flow<Boolean> = user.state.map { it.loading && it.profile == null }.distinctUntilChanged()

    override val known: Boolean get() = !config.authEnabled || user.state.value.let { it.sessionId == null || it.profile != null }

    override suspend fun refresh() {
        user.refresh()
    }

    override fun holdsAll(permissions: Set<String>): Boolean =
        permissions.isEmpty() || !config.authEnabled ||
            user.state.value.profile?.permissions.orEmpty().containsAll(permissions)
}
