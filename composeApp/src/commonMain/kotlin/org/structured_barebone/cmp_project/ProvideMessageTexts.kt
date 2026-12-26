package org.structured_barebone.cmp_project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import org.koin.compose.currentKoinScope
import org.structured_barebone.ui.BaseMessageTexts
import org.structured_barebone.ui.LocalMessageTexts
import org.structured_barebone.ui.MessageTexts

/** Adds the [MessageTexts] that features registered in their Koin modules to those of the base. */
@Composable
internal fun ProvideMessageTexts(content: @Composable () -> Unit) {
    val koin = currentKoinScope()
    val texts = remember(koin) { koin.getAll<MessageTexts>().fold(BaseMessageTexts, MessageTexts::plus) }
    CompositionLocalProvider(LocalMessageTexts provides texts, content = content)
}
