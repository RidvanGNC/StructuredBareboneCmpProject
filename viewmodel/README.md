# View models

- `SessionViewModel`: the sign-in gate (`CHECKING`, `SIGNED_OUT`, `SIGNED_IN`). Without a backend it is
  always signed in. A stored session is checked once at start (`GET /v1/auth/me`): a rejected session signs
  out, a network failure keeps the user signed in. A session that ends by itself posts an `AppMessage`.
- `LoginViewModel`, `ProfileViewModel`, `LanguageViewModel`, `AppearanceViewModel`, `TemplateViewModel`.
- `PagedList`: cursor paging for list screens. The query is a value the product defines (search text, filter,
  sort order); `setQuery(query, typing = true)` waits for a pause in the typing, every other change loads at
  once. A new query drops the old items and their cursor immediately; `refresh()` of the same query keeps the
  items, also when it fails. Records with the same `key` are shown once. `PagedListState` (in `:shared`, so
  `:ui` can draw it) has one `phase`: not started, first load, refreshing, loading more, loaded, end, empty, or
  a failure of the first page, the refresh or the next page (`retry()` repeats exactly that request). A view
  model creates one with its `viewModelScope`; it is not a view model itself. Example: `TemplateViewModel.records`.

State holds data (errors are `AppError`), never formatted text; the UI maps it to localized resources.
Testing note: `backgroundScope` coroutines did not run on `advanceUntilIdle` with the coroutines-test
version used here, so tests build a scope on the test scheduler (see `PagedListTest`).
