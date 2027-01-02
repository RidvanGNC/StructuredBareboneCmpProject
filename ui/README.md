# Shared UI components

Reusable Compose components that use the `theme` tokens and contain no business logic.

- Grouped lists: `SectionHeader`, `SectionCard`, `ListRow` (a title of up to two lines unless `titleMaxLines` allows more),
  `ChoiceRow` (one option of a single choice), `RowDivider`, `IconTile`, `AvatarCircle`.
- Screen parts: `ScreenHeader` (with a labelled back button when `onBack` is given, and the `LocalHeaderActions` of the app), `ScreenBody` (centered,
  width limited), `BodyText` (an explaining line or paragraph), `LoadingIndicator`, `StateMessage`.
- Wide windows: `ListDetailLayout` shows a list and its detail side by side, or one at a time when narrow.
- List screens: `PagedLazyList` and `PagedLazyGrid` draw a `PagedListState` completely (skeletons, empty, error
  with retry, "loading more", end) and ask for the next page when less than one screen is left. They scroll
  themselves, so they replace `ScreenBody`; put content above the items into `header`. Pass `onSignIn` while a guest sees only a part: the list then ends
  with "Sign in to see more" instead of an end or a refused page.
  <!-- setup:if sample -->
  Example: `SampleRecordList` in `packages/sample`.
  <!-- setup:end -->
- Skeletons: `ListRowSkeleton` is as high as the real `ListRow`; build others from `SkeletonLine` (one line of a
  text style) and `SkeletonBlock`. They stand still when `LocalReduceMotion` is true.
- `SearchField`, `StatusBadge`.
<!-- setup:if images -->
- Images from a server are not part of this module: the optional `packages/images` has `RemoteImage`, which fits into the
  `leading` slot of `ListRow`.
<!-- setup:end -->
- Icons: the shared set is `composeResources/drawable/ic_*.xml` (24 dp, one color, tinted by `Icon`), used as
  `org.structured_barebone.ui.resources.Res.drawable.ic_*`. Add icons here, not in a screen module.
- Input: `AppTextField`, `PasswordTextField`, `NumberTextField`, `MultilineTextField`, `ChoiceField` (menu),
  `CheckboxField`, all with an error line; `Form`, `FormErrorLine` and `SubmitButton` around them (see "Forms"). Dialogs:
  `ConfirmDialog`, `TypeToConfirmDialog`; their content scrolls when it does not fit.
- `hasPermissions("notes.note.delete")` shows or enables a part of a screen for users who hold the permission and follows
  its changes. It reads `UserPermissions` from Koin, the only component here that needs more than its parameters.
- Messages: `MessageBanner` renders an `AppMessage` (info, success, warning, error) with its localized text.
  `VersionConflictCard` explains `ErrorKind.VERSION_CONFLICT` and offers to load the current record.
- Values: `rememberValueFormatter()` (numbers, percent, money, dates) and `relativeTime()`.

`ScreenBody` keeps its content clear of the keyboard, the system bars and display cutouts. A screen with its own
scrolling list wraps the list in `SafeArea` instead.

## Forms

```kotlin
// ViewModel: errors are data. The names are those of the request body.
is Result.Error -> state.update { it.copy(errors = result.error.toFormErrors("name", "price")) }
fun onNameChange(value: String) = state.update { it.copy(name = value, errors = it.errors.edited("name")) }

// Screen
Form(onSubmit = viewModel::save) {
    AppTextField(state.name, viewModel::onNameChange, label, error = fieldErrorText(state.errors, "name"))
    NumberTextField(
        state.price, viewModel::onPriceChange, priceLabel, error = fieldErrorText(state.errors, "price"),
        maxFractionDigits = 2, imeAction = ImeAction.Done,
    )
}
state.errors.general?.let { FormErrorLine(errorText(it)) }
```

- The backend names a refused field by its JSON path: `email`, `address.postCode`, `items[0].name`. A name the form
  did not list goes into the general line. A check in the app uses the same type:
  `FormErrors(mapOf("name" to CodedText(TextCodes.FIELD_REQUIRED)))`.
- The server's own message is in one language and is never shown. Until the backend sends a code per field (its
  gap BE-13) every refused field says "Check this value."; `AppError.fieldCodes` is ready for the codes, and
  `ErrorMapping` in `:data` has to fill it once their JSON form is decided.
- The hardware Enter key submits from every single-line field; in `MultilineTextField` it starts a new line. Tab always
  moves on. The action key of a software keyboard goes to the next field; the last field gets `ImeAction.Done`.
- Keep the fields enabled while a request runs and ignore a second submit instead: a disabled field loses the focus, so
  the user could not type on after a refused request. `SubmitButton` works the same way: while `submitting` it ignores a
  press and is announced as disabled, but keeps its focus and its name.
- `NumberTextField` keeps plain text with a point, whatever the language shows; `toDecimalOrNull()` gives the number to send.

Password managers read the `contentType` of a field; `PasswordTextField` has it already (`ContentType.NewPassword`
where the user picks one):

| Platform | Filling in |
|---|---|
| Android 8 and later | through the autofill service of the system; not tried on a device yet |
| iOS | the keyboard offers saved passwords once the product sets up Associated Domains; unverified |
| Desktop | not supported by Compose; the user copies and pastes |

## Texts by code

`errorText(error)` gives the text for an `AppError`: the text of its `code` if a table has one, the waiting time for a
429 that names it, else the text of its kind. A 401 reads "sign in to continue"; that the session has expired is said only
to somebody who was signed in (`ErrorCodes.SESSION_EXPIRED`, set by `SessionManager`). A feature adds a table for its own codes, starting with its module id, in
its Koin module; the qualifier is needed because Koin replaces definitions of the same type and name:

```kotlin
single(named("notes")) { MessageTexts(mapOf("notes.archived" to Res.string.notes_archived)) }
```

The same table serves messages: `messages.post(AppMessage.success("notes.archived", title))`, or
`AppMessage.success()` for "Saved.". A message holds the code and the arguments, so its text changes with the language.
It disappears when the session ends, because it may name data of the user who leaves.
Pass numbers, `Money` and `Instant` as they are; they are formatted when the text is drawn. A text with a count goes into
the second map, `MessageTexts(texts, plurals = mapOf("notes.deleted" to Res.plurals.notes_deleted))`, and the count is the
first argument. An unknown code shows a general text.

## Shared texts

The module also owns the texts shared by every screen (common actions, language and theme names and the
error messages) in `composeResources`; `ErrorKind.messageResource()` maps an error category to its text.
Add a new `ErrorKind` there. Components take every other text as a parameter, so they stay language neutral.

Not included on purpose: file pickers, camera capture and other platform-specific pieces are product
driven. Add them behind `expect`/`actual` in this module when a product needs them, and implement iOS only
when it can be built and tested.

## Accessibility

| Part | Screen readers |
|---|---|
| `ScreenHeader`, `SectionHeader` | marked as headings |
| `ChoiceRow` | one radio button with its selected state; the group needs `Modifier.selectableGroup()` |
| `MessageBanner`, `StateMessage`, `VersionConflictCard` | announced when they appear (live region); an error banner interrupts |
| Fields with an error | marked as invalid with the text of the error, read when the user reaches the field |
| `FormErrorLine` | announced at once |
| `CheckboxField`, `ChoiceField` | a checkbox with its text; a menu with its label and value |
| `SubmitButton` | a disabled button with its label while a request runs |

Compose passes this to TalkBack on Android, VoiceOver on iOS, and through Java Accessibility to VoiceOver on
macOS and to NVDA or JAWS on Windows (only with the Java Access Bridge). Linux screen readers are not supported
by Compose. Announcements work on Android and iOS; Compose 1.12 does not pass live regions to desktop screen
readers, which read the text only when the user reaches it.

Fonts can be twice as large on a phone. Put chips and buttons that stand side by side into a `FlowRow`: a `Row` gives the
first ones all the width and squeezes the last one to nothing. Check a new screen at 360 dp with a font scale of 2; a
test sets it with `LocalDensity`, as in `ScreenLayoutTest`.
