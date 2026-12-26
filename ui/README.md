# Shared UI components

Reusable Compose components that use the `theme` tokens and contain no business logic.

- Grouped lists: `SectionHeader`, `SectionCard`, `ListRow`, `RowDivider`, `IconTile`, `AvatarCircle`.
- Screen parts: `ScreenHeader`, `ScreenBody` (centered, width limited), `LoadingIndicator`, `StateMessage`.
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
- Messages: `MessageBanner` renders an `AppMessage` (info, warning, error) with its localized text.

The module also owns the texts shared by every screen (common actions, language and theme names and the
error messages) in `composeResources`; `ErrorKind.messageResource()` maps an error category to its text.
Add a new `ErrorKind` there. Components take every other text as a parameter, so they stay language neutral.

Not included on purpose: file pickers, camera capture and other platform-specific pieces are product
driven. Add them behind `expect`/`actual` in this module when a product needs them, and implement iOS only
when it can be built and tested.
