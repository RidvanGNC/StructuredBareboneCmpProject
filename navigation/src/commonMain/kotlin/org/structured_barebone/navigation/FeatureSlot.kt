package org.structured_barebone.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import org.structured_barebone.feature.FeatureAccess

/** Shows what the installed features put into [slot], one after the other; nothing when there is none. */
@Composable
fun FeatureSlot(slot: AppSlot, navigator: AppNavigator) {
    LocalVisibleFeatures.current.slots(slot).forEach { (position, content) -> key(position) { content.content(navigator) } }
}

/**
 * The features as the current user sees them. A new instance replaces it when the answers of [access] may have changed,
 * which makes everything that reads it ask again.
 */
internal class VisibleFeatures(private val features: AppFeatures, private val access: FeatureAccess) {
    val menu: List<MenuEntry> = features.visibleMenu(access)
    val startPage: Any = features.visibleStartPage(access)

    fun allows(part: FeaturePart): Boolean = features.isVisible(part, access)
    fun slots(slot: AppSlot): List<IndexedValue<SlotContent>> = features.visibleSlots(slot, access)
}

internal val LocalVisibleFeatures = compositionLocalOf<VisibleFeatures> { error("FeatureSlot is only available in SetupNavGraph") }
