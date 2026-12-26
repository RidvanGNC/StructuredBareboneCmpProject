package org.structured_barebone.feature

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.merge

/**
 * What the current user may see: the [FeatureVisibilityPolicy] and the [UserPermissions] together. Both have to agree.
 * Without [permissions] there is nobody to ask, so nothing that declares a permission is shown.
 */
class FeatureAccess(private val registry: FeatureRegistry, private val permissions: UserPermissions? = null) {
    /** Emits whenever [allows] may have started to answer differently. */
    val changes: Flow<Unit> get() = merge(registry.changes, permissions?.changes ?: emptyFlow())

    /** @param featureId null for a part that belongs to the whole module: allowed while the module is active. */
    fun allows(moduleId: String, featureId: String? = null, requiredPermissions: Set<String> = emptySet()): Boolean {
        val visible = if (featureId == null) registry.isActive(moduleId) else registry.isVisible(moduleId, featureId)
        return visible && (requiredPermissions.isEmpty() || permissions?.holdsAll(requiredPermissions) == true)
    }
}
