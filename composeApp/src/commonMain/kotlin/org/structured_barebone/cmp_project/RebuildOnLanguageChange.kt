package org.structured_barebone.cmp_project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import org.structured_barebone.shared.model.AppLanguage

/**
 * Builds [content] anew when the language changes, so that no screen keeps text in the previous language, and hands the
 * saved state (`rememberSaveable`) of the old build over to the new one.
 */
@Composable
internal fun RebuildOnLanguageChange(language: AppLanguage, content: @Composable () -> Unit) {
    val parent = LocalSaveableStateRegistry.current
    val canBeSaved = { value: Any -> parent?.canBeSaved(value) ?: true }
    val savedState = rememberSaveable(
        saver = Saver(save = { it.registry.performSave() }, restore = { SavedState(it, canBeSaved) }),
    ) { SavedState(emptyMap(), canBeSaved) }
    // The old build is still in place here, so its current values are the ones carried over.
    val registry = remember(savedState, language) { savedState.handOver() }

    key(LanguageKey(language)) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides registry, content = content)
    }
}

private class SavedState(restored: Map<String, List<Any?>>, private val canBeSaved: (Any) -> Boolean) {
    var registry = SaveableStateRegistry(restored, canBeSaved)
        private set

    fun handOver(): SaveableStateRegistry =
        SaveableStateRegistry(registry.performSave(), canBeSaved).also { registry = it }
}

/** `rememberSaveable` finds its value by a hash of the keys around it, so that hash must not depend on the language. */
private class LanguageKey(private val language: AppLanguage) {
    override fun equals(other: Any?): Boolean = other is LanguageKey && other.language == language
    override fun hashCode(): Int = 0
}
