package org.structured_barebone.feature

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge
import org.structured_barebone.data.client.GuestAccess

/**
 * What the current user may see: the [FeatureVisibilityPolicy] and the [UserPermissions] together. Both have to agree.
 * Without [permissions] there is nobody to ask, so nothing that declares a permission is shown.
 *
 * Content that [guests] may see takes the place of the permissions: it is open to a guest, and to a signed-in user
 * without the permission too, because signing in takes nothing away. Everything else is closed for a guest.
 */
class FeatureAccess(
    private val registry: FeatureRegistry,
    private val permissions: UserPermissions? = null,
    private val guests: GuestAccess? = null,
) {
    /** Emits whenever [allows] may have started to answer differently. */
    val changes: Flow<Unit> get() = merge(registry.changes, permissions?.changes ?: emptyFlow(), guests?.changes ?: emptyFlow())

    /** Nobody is signed in, and signing in could show more. */
    val isGuest: Boolean get() = guests?.isGuest == true

    /** See [UserPermissions.loading]. */
    val loading: Flow<Boolean> get() = permissions?.loading ?: flowOf(false)

    /** See [UserPermissions.known]. */
    val permissionsKnown: Boolean get() = permissions?.known != false

    /** See [UserPermissions.refresh]. */
    suspend fun refreshPermissions() {
        permissions?.refresh()
    }

    /**
     * @param featureId null for a part that belongs to the whole module: allowed while the module is active.
     * @param guestContent the guest content the part belongs to, or [OPEN_TO_GUESTS]; null for a part that needs an account.
     */
    fun allows(
        moduleId: String,
        featureId: String? = null,
        requiredPermissions: Set<String> = emptySet(),
        guestContent: String? = null,
    ): Boolean {
        val visible = if (featureId == null) registry.isActive(moduleId) else registry.isVisible(moduleId, featureId)
        val open = when (guestContent) {
            null -> false
            OPEN_TO_GUESTS -> guests?.setting?.value?.enabled == true
            else -> guests?.isOpen(guestContent) == true
        }
        val held = requiredPermissions.isEmpty() || permissions?.holdsAll(requiredPermissions) == true
        return visible && (open || held && !isGuest)
    }

    companion object {
        /**
         * In place of a content key: a part that shows nothing the server protects, such as the profile page with its
         * settings. Guests see it whenever they are let in at all.
         */
        const val OPEN_TO_GUESTS = "*"
    }
}
