# Shared UI components

Reusable Compose components that use the `theme` tokens and contain no business logic.

- Grouped lists: `SectionHeader`, `SectionCard`, `ListRow`, `ChoiceRow` (one option of a single choice),
  `RowDivider`, `IconTile`, `AvatarCircle`.
- Screen parts: `ScreenHeader` (with a labelled back button when `onBack` is given), `ScreenBody` (centered,
  width limited), `LoadingIndicator`, `StateMessage`.
- Wide windows: `ListDetailLayout` shows a list and its detail side by side, or one at a time when narrow.
- List screens: `PagedLazyList` and `PagedLazyGrid` draw a `PagedListState` completely (skeletons, empty, error
  with retry, "loading more", end) and ask for the next page when less than one screen is left. They scroll
  themselves, so they replace `ScreenBody`; put content above the items into `header`. Example:
  `SampleRecordList` in `:screen:template`.
- Skeletons: `ListRowSkeleton` is as high as the real `ListRow`; build others from `SkeletonLine` (one line of a
  text style) and `SkeletonBlock`. They stand still when `LocalReduceMotion` is true.
- `SearchField`, `StatusBadge`.
- Icons: the shared set is `composeResources/drawable/ic_*.xml` (24 dp, one color, tinted by `Icon`), used as
  `org.structured_barebone.ui.resources.Res.drawable.ic_*`. Add icons here, not in a screen module.
- Input: `AppTextField`, `PasswordTextField`; dialogs: `ConfirmDialog`, `TypeToConfirmDialog`.
- `hasPermissions("notes.note.delete")` shows or enables a part of a screen for users who hold the permission and follows
  its changes. It reads `UserPermissions` from Koin, the only component here that needs more than its parameters.
- Messages: `MessageBanner` renders an `AppMessage` (info, warning, error) with its localized text.

`ScreenBody` keeps its content clear of the keyboard, the system bars and display cutouts. A screen with its own
scrolling list wraps the list in `SafeArea` instead.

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
| `MessageBanner`, `StateMessage` | announced when they appear (live region); an error banner interrupts |

Compose passes this to TalkBack on Android, VoiceOver on iOS, and through Java Accessibility to VoiceOver on
macOS and to NVDA or JAWS on Windows (only with the Java Access Bridge). Linux screen readers are not supported
by Compose. Announcements work on Android and iOS; Compose 1.12 does not pass live regions to desktop screen
readers, which read the text only when the user reaches it.
