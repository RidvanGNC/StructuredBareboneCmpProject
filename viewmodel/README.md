# View models

- `SessionViewModel`: gives the app shell the session of `SessionManager` (`:data`): the state `CHECKING`,
  `SIGNED_OUT`, `GUEST` (accounts are optional and the server lets guests in) or `SIGNED_IN` and the scope that owns the open screens. Without
  accounts it is always signed in.
- `ProfileViewModel`: shows the shared `CurrentUser` (`:data`) and refreshes it on request; it does not load a profile of
  its own.
- `LoginViewModel`, `LanguageViewModel`, `AppearanceViewModel`. View models of a feature live in its own module.
- `PagedList`: cursor paging for list screens. The query is a value the product defines (search text, filter,
  sort order); `setQuery(query, typing = true)` waits for a pause in the typing, every other change loads at
  once. A new query drops the old items and their cursor immediately; `refresh()` of the same query keeps the
  items, also when it fails. Records with the same `key` are shown once. `PagedListState` (in `:shared`, so
  `:ui` can draw it) has one `phase`: not started, first load, refreshing, loading more, loaded, end, empty, or
  a failure of the first page, the refresh or the next page (`retry()` repeats exactly that request). A view
  model creates one with its `viewModelScope`; it is not a view model itself.
  <!-- setup:if sample -->
  Example: `WorkspaceViewModel.records` in `packages/sample`.
  <!-- setup:end -->

State holds data (errors are `AppError`), never formatted text; the UI maps it to localized resources.
Testing note: `backgroundScope` coroutines did not run on `advanceUntilIdle` with the coroutines-test
version used here, so tests build a scope on the test scheduler (see `PagedListTest`).
