# View models

- `SessionViewModel`: gives the app shell the session of `SessionManager` (`:data`): the state `CHECKING`,
  `SIGNED_OUT` or `SIGNED_IN` and the scope that owns the open screens. Without a backend it is always signed in.
- `LoginViewModel`, `ProfileViewModel`, `LanguageViewModel`, `AppearanceViewModel`, `TemplateViewModel`.
- `PagedList`: debounced search and cursor paging for list screens. A view model creates one with its
  `viewModelScope` and exposes `state`; a new query or refresh cancels the request in flight, and a failed
  page keeps the items already shown. It is not a view model itself.

State holds data (errors are `AppError`), never formatted text; the UI maps it to localized resources.
Testing note: `backgroundScope` coroutines did not run on `advanceUntilIdle` with the coroutines-test
version used here, so tests build a scope on the test scheduler (see `PagedListTest`).
