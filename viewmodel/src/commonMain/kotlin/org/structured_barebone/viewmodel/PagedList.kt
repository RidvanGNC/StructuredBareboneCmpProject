package org.structured_barebone.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.Page
import org.structured_barebone.shared.model.PagedListState
import org.structured_barebone.shared.model.PagedPhase
import org.structured_barebone.shared.model.Result

/**
 * Cursor paging for list screens. The query is a value the product defines, for example a data class with search
 * text, filter and sort order. A new query drops the items and the cursor of the old one at once, so results of two
 * queries never mix; reloading the same query keeps its items until the answer arrives, also when it fails. Records
 * with the same [key] are shown once.
 *
 * It is not a ViewModel: a ViewModel creates one with its `viewModelScope` and exposes [state]. Call it from the
 * main thread only.
 */
class PagedList<Q, T>(
    initialQuery: Q,
    private val scope: CoroutineScope,
    private val key: (T) -> Any,
    private val typingDelayMillis: Long = DEFAULT_TYPING_DELAY_MILLIS,
    private val load: suspend (query: Q, cursor: String?) -> Result<Page<T>>,
) {
    private val mutableState = MutableStateFlow(PagedListState<Q, T>(initialQuery))
    val state: StateFlow<PagedListState<Q, T>> = mutableState.asStateFlow()

    private var job: Job? = null
    private var nextCursor: String? = null

    /** Loads the first page when nothing was requested yet; a screen calls it when it opens. */
    fun start() {
        if (mutableState.value.phase == PagedPhase.NotStarted) refresh()
    }

    /**
     * Switches to another query and loads it. Pass [typing] for text input: the request then waits until the user
     * pauses. Filter and sort changes load immediately, together with text that is still waiting.
     */
    fun setQuery(query: Q, typing: Boolean = false) {
        if (query == mutableState.value.query) return
        nextCursor = null
        mutableState.value = PagedListState(query, phase = PagedPhase.FirstLoad)
        loadFirstPage(if (typing) typingDelayMillis else 0)
    }

    /** Loads the first page again for the current query. */
    fun refresh() {
        mutableState.update {
            it.copy(phase = if (it.items.isEmpty()) PagedPhase.FirstLoad else PagedPhase.Refreshing)
        }
        loadFirstPage()
    }

    /** Appends the next page; does nothing while a request runs or after the last page. */
    fun loadMore() {
        val cursor = nextCursor ?: return
        val current = mutableState.value
        when (current.phase) {
            PagedPhase.Loaded, is PagedPhase.RefreshFailed, is PagedPhase.NextPageFailed -> Unit
            else -> return
        }
        mutableState.update { it.copy(phase = PagedPhase.LoadingMore) }
        launchLoad(shown = current.items, from = cursor, onError = PagedPhase::NextPageFailed)
    }

    /** Repeats the request that failed; does nothing when none did. */
    fun retry() {
        when (mutableState.value.phase) {
            is PagedPhase.FirstPageFailed, is PagedPhase.RefreshFailed -> refresh()
            is PagedPhase.NextPageFailed -> loadMore()
            else -> Unit
        }
    }

    private fun loadFirstPage(delayMillis: Long = 0) = launchLoad(
        shown = emptyList(),
        from = null,
        delayMillis = delayMillis,
        onError = if (mutableState.value.items.isEmpty()) PagedPhase::FirstPageFailed else PagedPhase::RefreshFailed,
    )

    /** Replaces the running request. The cursor of the shown items stays valid until the new answer is in. */
    private fun launchLoad(
        shown: List<T>,
        from: String?,
        delayMillis: Long = 0,
        onError: (AppError) -> PagedPhase,
    ) {
        job?.cancel()
        job = scope.launch {
            delay(delayMillis)
            var cursor = from
            while (true) {
                val result = load(mutableState.value.query, cursor)
                // A loader that ignores cancellation must not write into the list of a newer request.
                ensureActive()
                when (result) {
                    is Result.Error -> {
                        mutableState.update { it.copy(phase = onError(result.error)) }
                        return@launch
                    }
                    is Result.Success -> {
                        // A server that repeats a cursor would be asked forever.
                        val next = result.data.nextCursor.takeIf { it != cursor }
                        val items = (shown + result.data.items).distinctBy(key)
                        // A page without new records is skipped, so a load always shows more or reaches the end.
                        if (items.size > shown.size || next == null) {
                            nextCursor = next
                            mutableState.update { it.copy(items = items, phase = idlePhase(items, next)) }
                            return@launch
                        }
                        cursor = next
                    }
                }
            }
        }
    }

    private fun idlePhase(items: List<T>, next: String?): PagedPhase = when {
        next != null -> PagedPhase.Loaded
        items.isEmpty() -> PagedPhase.Empty
        else -> PagedPhase.End
    }

    companion object {
        const val DEFAULT_TYPING_DELAY_MILLIS = 300L
    }
}
