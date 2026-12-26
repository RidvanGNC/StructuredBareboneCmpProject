package org.structured_barebone.cmp_project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * Remembers which scope of an `AppGate` the open pages belong to, for the length of a session.
 *
 * The first scope a session opens takes over what is there: the page a guest signed in from, or nothing. From then on
 * everything belongs to that scope and has to go when it is lost or another one follows, also when the app was restarted
 * in between.
 */
internal class PageOwner(private var scope: String? = null, private var generation: Int = 0) {
    /** False after a restart: the scope is not lost then, it is only not known again yet. */
    private var isOpen = false

    /** A number that changes when the pages of [next] must not get anything of the pages before. */
    fun follow(next: String?): Int {
        val lost = next == null && isOpen
        val replaced = next != null && scope != null && next != scope
        if (lost || replaced) generation++
        if (lost || next != null) scope = next
        isOpen = next != null
        return generation
    }

    companion object {
        val Saver = listSaver<PageOwner, Any?>({ listOf(it.scope, it.generation) }, { PageOwner(it[0] as String?, it[1] as Int) })
    }
}

/** See [PageOwner.follow]. */
@Composable
internal fun pageGeneration(scope: String?): Int {
    val owner = rememberSaveable(saver = PageOwner.Saver) { PageOwner() }
    return remember(owner, scope) { owner.follow(scope) }
}
