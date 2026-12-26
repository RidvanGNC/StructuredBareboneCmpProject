package org.structured_barebone.shared.model

/** One page of a cursor-paged list; [nextCursor] is null on the last page. */
data class Page<T>(val items: List<T>, val nextCursor: String?)

/**
 * What a paged list is doing right now. The phases exclude each other, so a list is never "loading and empty".
 * [Refreshing], [LoadingMore], [Loaded], [End], [RefreshFailed] and [NextPageFailed] always come with items.
 */
sealed interface PagedPhase {
    /** Nothing was requested yet; this is not an empty result. */
    data object NotStarted : PagedPhase

    /** The current query has no answer yet (also while waiting for the user to stop typing). */
    data object FirstLoad : PagedPhase

    /** The same query is loaded again; its items stay visible. */
    data object Refreshing : PagedPhase
    data object LoadingMore : PagedPhase

    /** Idle, and the server has more pages. */
    data object Loaded : PagedPhase

    /** Idle, and every page is loaded. */
    data object End : PagedPhase

    /** The server answered: there is no record for this query. */
    data object Empty : PagedPhase
    data class FirstPageFailed(val error: AppError) : PagedPhase
    data class RefreshFailed(val error: AppError) : PagedPhase
    data class NextPageFailed(val error: AppError) : PagedPhase
}

/** The [items] always belong to [query]: a new query starts without items. */
data class PagedListState<Q, T>(
    val query: Q,
    val items: List<T> = emptyList(),
    val phase: PagedPhase = PagedPhase.NotStarted,
)
