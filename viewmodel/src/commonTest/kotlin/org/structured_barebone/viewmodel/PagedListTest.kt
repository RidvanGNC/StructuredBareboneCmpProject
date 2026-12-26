package org.structured_barebone.viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Page
import org.structured_barebone.shared.model.PagedListState
import org.structured_barebone.shared.model.PagedPhase
import org.structured_barebone.shared.model.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// advanceUntilIdle, advanceTimeBy and testScheduler are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class PagedListTest {
    /** A query as a product defines it: search text plus a filter. */
    private data class Query(val text: String = "", val openOnly: Boolean = false)

    private val pages = mapOf(
        null to Page(listOf("a", "b"), "p2"),
        "p2" to Page(listOf("c"), null),
    )

    /**
     * A scope on the test scheduler. `backgroundScope` is not used: its coroutines did not run on
     * `advanceUntilIdle` with the coroutines-test version of this project.
     */
    private fun pagedTest(block: suspend TestScope.(CoroutineScope) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        try {
            block(scope)
        } finally {
            scope.cancel()
        }
    }

    private val offline = Result.Error(AppError(ErrorKind.NETWORK_UNREACHABLE))

    private fun pagedList(
        scope: CoroutineScope,
        load: suspend (query: Query, cursor: String?) -> Result<Page<String>> = { _, cursor -> Result.Success(pages.getValue(cursor)) },
    ) = PagedList(Query(), scope, key = { it }, load = load)

    private val PagedList<Query, String>.items get() = state.value.items
    private val PagedList<Query, String>.phase get() = state.value.phase

    @Test
    fun a_list_that_was_never_loaded_is_not_an_empty_one() = pagedTest { scope ->
        val list = pagedList(scope) { _, _ -> Result.Success(Page(emptyList(), null)) }
        assertEquals(PagedPhase.NotStarted, list.phase)

        list.start()
        assertEquals(PagedPhase.FirstLoad, list.phase)
        advanceUntilIdle()
        assertEquals(PagedPhase.Empty, list.phase)
    }

    @Test
    fun start_loads_only_once() = pagedTest { scope ->
        var loads = 0
        val list = pagedList(scope) { _, _ -> Result.Success(Page(listOf("a"), null)).also { loads++ } }

        repeat(2) {
            list.start()
            advanceUntilIdle()
        }

        assertEquals(1, loads)
    }

    @Test
    fun first_page_then_more_until_the_cursor_ends() = pagedTest { scope ->
        val list = pagedList(scope)

        list.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), list.items)
        assertEquals(PagedPhase.Loaded, list.phase)

        list.loadMore()
        assertEquals(PagedPhase.LoadingMore, list.phase)
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), list.items)
        assertEquals(PagedPhase.End, list.phase)

        list.loadMore()
        advanceUntilIdle()
        assertEquals(3, list.items.size)
    }

    @Test
    fun rapid_typing_loads_once_with_the_last_query() = pagedTest { scope ->
        val queries = mutableListOf<String>()
        val list = pagedList(scope) { query, _ ->
            queries += query.text
            Result.Success(Page(listOf(query.text), null))
        }

        list.setQuery(Query("a"), typing = true)
        advanceTimeBy(100)
        list.setQuery(Query("ab"), typing = true)
        advanceTimeBy(100)
        list.setQuery(Query("abc"), typing = true)
        advanceTimeBy(299)
        assertTrue(queries.isEmpty())
        advanceUntilIdle()

        assertEquals(listOf("abc"), queries)
        assertEquals(PagedListState(Query("abc"), listOf("abc"), PagedPhase.End), list.state.value)
    }

    @Test
    fun a_filter_change_loads_at_once_with_the_text_still_waiting() = pagedTest { scope ->
        val queries = mutableListOf<Query>()
        val list = pagedList(scope) { query, _ -> Result.Success(Page(listOf("a"), null)).also { queries += query } }

        list.setQuery(Query("ab"), typing = true)
        list.setQuery(Query("ab", openOnly = true))
        runCurrent()
        assertEquals(listOf(Query("ab", openOnly = true)), queries)

        advanceUntilIdle()
        assertEquals(1, queries.size)
    }

    @Test
    fun a_slow_answer_for_an_old_query_is_discarded() = pagedTest { scope ->
        val slow = CompletableDeferred<Result<Page<String>>>()
        val list = pagedList(scope) { query, _ ->
            // The loader ignores cancellation, as a callback based client could.
            if (query.text == "old") withContext(NonCancellable) { slow.await() } else Result.Success(Page(listOf(query.text), null))
        }

        list.setQuery(Query("old"))
        advanceUntilIdle()
        list.setQuery(Query("new"))
        advanceUntilIdle()
        slow.complete(Result.Success(Page(listOf("stale"), null)))
        advanceUntilIdle()

        assertEquals(listOf("new"), list.items)
    }

    @Test
    fun old_results_are_not_shown_for_a_new_query() = pagedTest { scope ->
        val list = pagedList(scope)
        list.refresh()
        advanceUntilIdle()

        list.setQuery(Query("new"), typing = true)

        assertEquals(PagedListState<Query, String>(Query("new"), emptyList(), PagedPhase.FirstLoad), list.state.value)
    }

    @Test
    fun a_new_query_never_travels_with_the_old_cursor() = pagedTest { scope ->
        val requests = mutableListOf<Pair<String, String?>>()
        val list = pagedList(scope) { query, cursor ->
            requests += query.text to cursor
            Result.Success(Page(listOf("$query/$cursor"), "p2"))
        }
        list.refresh()
        advanceUntilIdle()

        list.setQuery(Query("new"), typing = true)
        advanceTimeBy(100)
        list.loadMore()
        advanceUntilIdle()

        assertEquals(listOf<Pair<String, String?>>("" to null, "new" to null), requests)
    }

    @Test
    fun setting_the_same_query_again_changes_nothing() = pagedTest { scope ->
        val list = pagedList(scope)
        list.refresh()
        advanceUntilIdle()

        list.setQuery(Query())

        assertEquals(listOf("a", "b"), list.items)
        assertEquals(PagedPhase.Loaded, list.phase)
    }

    @Test
    fun a_failed_page_keeps_the_items_already_shown() = pagedTest { scope ->
        var fail = false
        val list = pagedList(scope) { _, cursor -> if (fail) offline else Result.Success(pages.getValue(cursor)) }
        list.refresh()
        advanceUntilIdle()

        fail = true
        list.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), list.items)
        assertEquals(PagedPhase.NextPageFailed(offline.error), list.phase)

        fail = false
        list.retry()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), list.items)
        assertEquals(PagedPhase.End, list.phase)
    }

    @Test
    fun a_failed_first_page_shows_an_error_and_no_items() = pagedTest { scope ->
        var fail = true
        val list = pagedList(scope) { _, cursor -> if (fail) offline else Result.Success(pages.getValue(cursor)) }

        list.refresh()
        advanceUntilIdle()
        assertTrue(list.items.isEmpty())
        assertEquals(PagedPhase.FirstPageFailed(offline.error), list.phase)

        fail = false
        list.retry()
        assertEquals(PagedPhase.FirstLoad, list.phase)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), list.items)
    }

    @Test
    fun a_failed_refresh_of_the_same_query_keeps_the_items_and_their_cursor() = pagedTest { scope ->
        var fail = false
        val list = pagedList(scope) { _, cursor -> if (fail) offline else Result.Success(pages.getValue(cursor)) }
        list.refresh()
        advanceUntilIdle()

        fail = true
        list.refresh()
        assertEquals(PagedPhase.Refreshing, list.phase)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), list.items)
        assertEquals(PagedPhase.RefreshFailed(offline.error), list.phase)

        fail = false
        list.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), list.items)
    }

    @Test
    fun a_refresh_replaces_the_items() = pagedTest { scope ->
        var name = "before"
        val list = pagedList(scope) { _, _ -> Result.Success(Page(listOf(name), null)) }
        list.refresh()
        advanceUntilIdle()

        name = "after"
        list.refresh()
        advanceUntilIdle()

        assertEquals(listOf("after"), list.items)
    }

    @Test
    fun a_record_on_two_pages_is_shown_once() = pagedTest { scope ->
        val list = pagedList(scope) { _, cursor ->
            Result.Success(if (cursor == null) Page(listOf("a", "b"), "p2") else Page(listOf("b", "c"), null))
        }
        list.refresh()
        advanceUntilIdle()
        list.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("a", "b", "c"), list.items)
    }

    @Test
    fun a_page_without_new_records_is_skipped() = pagedTest { scope ->
        val list = pagedList(scope) { _, cursor ->
            Result.Success(
                when (cursor) {
                    null -> Page(emptyList(), "p2")
                    "p2" -> Page(listOf("a"), "p3")
                    "p3" -> Page(listOf("a"), "p4")
                    else -> Page(listOf("b"), null)
                },
            )
        }

        list.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a"), list.items)
        assertEquals(PagedPhase.Loaded, list.phase)

        list.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), list.items)
    }

    @Test
    fun a_server_that_repeats_its_cursor_ends_the_list() = pagedTest { scope ->
        val list = pagedList(scope) { _, _ -> Result.Success(Page(listOf("a"), "p2")) }
        list.refresh()
        advanceUntilIdle()
        list.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("a"), list.items)
        assertEquals(PagedPhase.End, list.phase)
    }
}
