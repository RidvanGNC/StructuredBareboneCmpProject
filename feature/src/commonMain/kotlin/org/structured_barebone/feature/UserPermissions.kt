package org.structured_barebone.feature

import kotlinx.coroutines.flow.Flow

/**
 * What the signed-in user may do, as far as the server told the app. The base defines no permission keys: it only
 * evaluates the ones a feature declares, together with [FeatureVisibilityPolicy]. It shapes the interface; the server
 * authorizes every operation.
 */
interface UserPermissions {
    /** Emits whenever [holdsAll] may have started to answer differently. */
    val changes: Flow<Unit>

    /** True when the user holds every one of [permissions]; always true for an empty set. */
    fun holdsAll(permissions: Set<String>): Boolean
}
