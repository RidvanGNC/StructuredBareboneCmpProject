package org.structured_barebone.cmp_project

import kotlin.test.Test
import kotlin.test.assertEquals

class PageOwnerTest {
    /** How often the pages start anew while the gate names [scopes] one after the other. */
    private fun PageOwner.starts(vararg scopes: String?) = scopes.map(::follow)

    @Test
    fun the_first_scope_of_a_session_takes_over_what_is_open() =
        assertEquals(listOf(0, 0, 0), PageOwner().starts(null, "a", "a"))

    @Test
    fun another_scope_drops_the_pages_of_the_one_before() =
        assertEquals(listOf(0, 1, 2), PageOwner().starts("a", "b", "a"))

    @Test
    fun a_lost_scope_drops_them_at_once_and_only_once() =
        assertEquals(listOf(0, 1, 1, 1, 2), PageOwner().starts("a", null, null, "b", "a"))

    @Test
    fun after_a_restart_only_the_scope_of_before_finds_its_pages() {
        assertEquals(listOf(3, 3, 3), PageOwner("a", 3).starts(null, null, "a"))
        assertEquals(listOf(3, 4), PageOwner("a", 3).starts(null, "b"))
    }
}
