package org.structured_barebone.packages.tenant.runtime

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.packages.tenant.data.TenantRepository
import org.structured_barebone.packages.tenant.model.TenantBootstrap
import org.structured_barebone.packages.tenant.model.TenantRef
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.Result

sealed interface TenantSessionState {
    /** Nobody is signed in, or nothing has asked for the tenants yet. */
    data object Idle : TenantSessionState
    data object Loading : TenantSessionState

    /**
     * The server has answered. The active tenant is the one of this device; without one the user has to choose, or does
     * not belong to any tenant.
     */
    data class Ready(val bootstrap: TenantBootstrap) : TenantSessionState
    data class Error(val error: AppError) : TenantSessionState
}

/**
 * The tenant the signed-in user works in on this device.
 *
 * The server is asked for the memberships once per session and again after a 403. It also remembers the last choice of
 * the user, which may come from another device: a new session starts with it, a running one keeps its own tenant, even
 * across restarts, as long as the server lists it.
 *
 * A change happens in two steps. [state] names the new tenant and the requests stop naming the old one; only when the
 * old pages and their view models are gone does [open] send the new one. So nothing that was started for one tenant
 * reaches another.
 *
 * @param scope single-threaded (the main thread), and lives as long as the process: a choice is carried out even when
 * the screen that asked for it is gone.
 */
class TenantSessionStore(
    private val repository: TenantRepository,
    private val header: TenantHeader,
    private val tokens: TokenProvider,
    private val settings: Settings,
    private val messages: AppMessages,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow<TenantSessionState>(TenantSessionState.Idle)
    val state: StateFlow<TenantSessionState> = mutableState.asStateFlow()

    val activeTenantId: StateFlow<String?> = state.map { it.activeTenant?.id }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The tenant whose pages may be shown; see [open]. */
    val openTenantId: StateFlow<String?> = header.open.map { it?.tenantId }.stateIn(scope, SharingStarted.Eagerly, null)

    private val mutableOpenedSession = MutableStateFlow<Long?>(null)

    /** The last session a tenant was opened in, for the [SessionGate][org.structured_barebone.data.client.SessionGate]. */
    val openedSession: StateFlow<Long?> = mutableOpenedSession.asStateFlow()

    private val mutableSwitching = MutableStateFlow(false)

    /** True while the server is carrying out a choice; the current tenant stays until it has agreed. */
    val switching: StateFlow<Boolean> = mutableSwitching.asStateFlow()

    private var request: Job? = null

    init {
        scope.launch {
            // Perhaps only a permission is missing, perhaps the membership is gone. One question per refusal; when the
            // answer is the same, nothing changes and nothing is loaded again.
            header.forbidden.collect { if (it == state.value.activeTenant?.id && request?.isActive != true) ask() }
        }
    }

    /** Asks for the memberships, the first time or again. Pages are not shown until the answer is there. */
    fun load() {
        // The gate can be on the screen for a moment longer than the session.
        if (tokens.sessionId.value == null) return
        show(TenantSessionState.Loading)
        ask()
    }

    /** Changes to another tenant. A failure is shown as a message, and the current tenant stays. */
    fun select(tenantId: String) {
        if (switching.value || tenantId == state.value.activeTenant?.id) return
        start {
            mutableSwitching.value = true
            val result = repository.selectActiveTenant(tenantId)
            mutableSwitching.value = false
            when (result) {
                is Result.Success -> show(TenantSessionState.Ready(result.data))
                is Result.Error -> {
                    messages.post(AppMessage(MessageSeverity.ERROR, result.error))
                    // The list the user chose from is out of date.
                    if (result.error.kind == ErrorKind.FORBIDDEN) loadCurrent()
                }
            }
        }
    }

    /** Lets requests name [tenantId]. To be called when nothing of the tenant before is left on the screen. */
    fun open(tenantId: String) {
        val sessionId = tokens.sessionId.value ?: return
        if (tenantId != state.value.activeTenant?.id) return
        header.open(OpenTenant(sessionId, tenantId))
        // Only now, because a page that a guest has left open loads again as soon as it hears of it.
        mutableOpenedSession.value = sessionId
    }

    /** Forgets everything about the user who is leaving. */
    fun clear() {
        giveUp()
        header.open(null)
        settings.remove(KEY_SUBJECT)
        settings.remove(KEY_TENANT)
        mutableState.value = TenantSessionState.Idle
    }

    fun close() = scope.cancel()

    private fun ask() = start { loadCurrent() }

    /** The latest request decides; an earlier one that is still running is given up. */
    private fun start(block: suspend () -> Unit) {
        giveUp()
        request = scope.launch { block() }
    }

    private fun giveUp() {
        request?.cancel()
        mutableSwitching.value = false
    }

    private suspend fun loadCurrent() {
        when (val result = currentBootstrap()) {
            is Result.Success -> show(TenantSessionState.Ready(result.data))
            // Whoever is already working is not interrupted by a server that does not answer.
            is Result.Error -> if (state.value !is TenantSessionState.Ready) show(TenantSessionState.Error(result.error))
        }
    }

    /** The answer of the server for the tenant of this device, which may differ from the one the server names. */
    private suspend fun currentBootstrap(): Result<TenantBootstrap> {
        val result = repository.loadBootstrap()
        val loaded = (result as? Result.Success)?.data ?: return result
        val listed = loaded.memberships.map { it.tenant.id }
        val own = settings.getStringOrNull(KEY_TENANT)?.takeIf { settings.getStringOrNull(KEY_SUBJECT) == loaded.subjectId }
        val wanted = when (own) {
            null -> loaded.activeTenant?.id ?: listed.singleOrNull()
            in listed -> own
            // Never on to one of several others unasked: the user would go on working in the wrong place.
            else -> listed.singleOrNull()
        }
        return when (wanted) {
            loaded.activeTenant?.id -> result
            null -> Result.Success(loaded.copy(activeTenant = null, packageEntitlements = emptyList()))
            // Entitlements are always those of the tenant the server considers active.
            else -> repository.selectActiveTenant(wanted)
        }
    }

    private fun show(next: TenantSessionState) {
        val before = state.value.activeTenant
        val now = next.activeTenant
        if (before?.id != now?.id) header.open(null)
        if (before != null && before.id != now?.id) {
            // It may name data of the tenant before.
            messages.dismiss()
            val lost = next is TenantSessionState.Ready && next.bootstrap.memberships.none { it.tenant.id == before.id }
            if (lost) messages.post(AppMessage(MessageSeverity.WARNING, CodedText(MEMBERSHIP_LOST, before.displayName)))
        }
        if (now != null) {
            settings.putString(KEY_SUBJECT, (next as TenantSessionState.Ready).bootstrap.subjectId)
            settings.putString(KEY_TENANT, now.id)
        }
        mutableState.value = next
    }

    private val TenantSessionState.activeTenant: TenantRef? get() = (this as? TenantSessionState.Ready)?.bootstrap?.activeTenant

    companion object {
        /** Code of the message that names the tenant the user was removed from. */
        const val MEMBERSHIP_LOST = "tenant.membership_lost"
        private const val KEY_SUBJECT = "tenant.subject"
        private const val KEY_TENANT = "tenant.id"
    }
}
