package org.structured_barebone.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import kotlinx.coroutines.flow.Flow
import org.structured_barebone.feature.FeatureAccess

/**
 * Shows what the installed features put into [slot], one after the other, or [empty] when the user may see none of it.
 * Right after signing in the permissions are still on their way; [empty] waits for the answer.
 */
@Composable
fun FeatureSlot(slot: AppSlot, navigator: AppNavigator, empty: @Composable () -> Unit = {}) {
    val features = LocalVisibleFeatures.current
    val visible = features.slots(slot)
    visible.forEach { (position, content) -> key(position) { content.content(navigator) } }
    if (visible.isEmpty()) {
        val loading by features.loading.collectAsState(initial = null)
        if (loading == false) empty()
    }
}

/**
 * The features as the current user sees them. A new instance replaces it when the answers of [access] may have changed,
 * which makes everything that reads it ask again.
 */
internal class VisibleFeatures(private val features: AppFeatures, private val access: FeatureAccess) {
    val isGuest: Boolean = access.isGuest
    val menu: List<MenuEntry> = features.visibleMenu(access)

    fun allows(part: FeaturePart): Boolean = features.isVisible(part, access)

    /** See [FeatureAccess.loading]. */
    val loading: Flow<Boolean> get() = access.loading

    /** See [FeatureAccess.permissionsKnown]. */
    val permissionsKnown: Boolean get() = access.permissionsKnown

    suspend fun refreshPermissions() = access.refreshPermissions()

    fun slots(slot: AppSlot): List<IndexedValue<SlotContent>> = features.visibleSlots(slot, access)
}

internal val LocalVisibleFeatures = compositionLocalOf<VisibleFeatures> { error("FeatureSlot is only available in SetupNavGraph") }
