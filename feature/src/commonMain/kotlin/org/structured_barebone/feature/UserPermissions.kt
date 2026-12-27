package org.structured_barebone.feature

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * What the signed-in user may do, as far as the server told the app. The base defines no permission keys: it only
 * evaluates the ones a feature declares, together with [FeatureVisibilityPolicy]. It shapes the interface; the server
 * authorizes every operation.
 */
interface UserPermissions {
    /** Emits whenever [holdsAll] may have started to answer differently. */
    val changes: Flow<Unit>

    /** True while the permissions of a new session are on their way, so a "no" from [holdsAll] is not the last word. */
    val loading: Flow<Boolean> get() = flowOf(false)

    /**
     * False until the server has named the permissions of this session, also while it cannot be reached: a "no" from
     * [holdsAll] then says nothing about the user. A change is announced by [changes].
     */
    val known: Boolean get() = true

    /** Asks the server again; the answer arrives through [changes]. */
    suspend fun refresh() {}

    /** True when the user holds every one of [permissions]; always true for an empty set. */
    fun holdsAll(permissions: Set<String>): Boolean
}
