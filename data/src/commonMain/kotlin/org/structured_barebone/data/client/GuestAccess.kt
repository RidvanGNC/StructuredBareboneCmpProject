package org.structured_barebone.data.client

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import org.structured_barebone.data.domain.GuestAccessRepository
import org.structured_barebone.data.model.GuestContent
import org.structured_barebone.data.model.GuestSetting
import org.structured_barebone.shared.model.Result

/**
 * What a user without an account may see. The server decides it ([GuestAccessRepository]) and enforces it; the app only
 * follows. It exists with [AccountMode.OPTIONAL] only and is closed while the server has not opened it.
 *
 * [SessionManager] loads the setting when the app starts and whenever a session ends, before it lets a guest in. An
 * answer that is late, missing or unreadable counts as closed.
 */
class GuestAccess(
    private val config: AppConfig,
    private val source: GuestAccessRepository,
    private val user: CurrentUser,
    private val gate: SessionGate? = null,
) {
    private val mutableSetting = MutableStateFlow(GuestSetting())
    val setting: StateFlow<GuestSetting> = mutableSetting.asStateFlow()

    private val openSession: Long? get() = user.state.value.sessionId?.takeIf { gate == null || gate.openedSession.value == it }
    private val sessionId: Flow<Long?> = combine(user.state, gate?.openedSession ?: flowOf(null)) { _, _ -> openSession }.distinctUntilChanged()

    /** Nobody is signed in although the app has accounts, or the [gate] is still closed for whoever is. */
    val isGuest: Boolean get() = config.accounts == AccountMode.OPTIONAL && openSession == null

    /** Emits at first and whenever [isGuest] or [isOpen] may have started to answer differently. */
    val changes: Flow<Unit> = combine(mutableSetting, sessionId) { _, _ -> }

    /**
     * Emits when the guest has signed in and the [gate] is open. A view model that has loaded data for a guest loads it again, because the page
     * stays open: `guests.signedIn.onEach { records.refresh() }.launchIn(viewModelScope)`.
     */
    val signedIn: Flow<Unit> = sessionId.drop(1).filterNotNull().map { }

    /** True when guests may see the content [key], in part or in full. */
    fun isOpen(key: String): Boolean = setting.value.content.any { it.key == key }

    /**
     * The limits of the content [key] while a guest is looking at it; null as soon as somebody is signed in. A list with
     * [GuestContent.maxRecords] ends with "sign in to see more".
     */
    fun preview(key: String): GuestContent? = setting.value.content.find { it.key == key && isGuest }

    /** [preview] with its changes, for the state of a screen. */
    fun previewFlow(key: String): Flow<GuestContent?> = changes.map { preview(key) }.distinctUntilChanged()

    internal suspend fun load() {
        if (config.accounts != AccountMode.OPTIONAL) return
        val answer = withTimeoutOrNull(config.sessionCheckWaitMillis) { source.setting() }
        mutableSetting.value = (answer as? Result.Success)?.data ?: GuestSetting()
    }
}
