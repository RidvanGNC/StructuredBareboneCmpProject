# Feature registry

Features are compiled into the app. A `FeatureModule` describes one: id, version, the feature ids it
offers, the Koin modules it needs and `onStartup` / `onSignedIn` / `onSessionEnded` hooks. Nothing is downloaded or executed
at run time; the server can only change which compiled features the user may see.

- `FeatureVisibilityPolicy` decides visibility. The base template uses `AllFeaturesVisible`. A product
  with entitlements registers its own `FeatureVisibilityPolicy` in Koin; the optional `:packages:tenant`
  provides `EntitlementVisibilityPolicy`, which shows only features the server granted. A policy that
  depends on changing state also emits on `changes`, so the menu follows it.
- `UserPermissions` answers what the signed-in user may do (`holdsAll`) and emits on `changes`. `known` is false until
  the server has answered, also while it cannot be reached; a "no" is not a refusal then, and `refresh()` asks again. The base registers
  `AccountPermissions`, which reads the profile; the rules are in `docs/architecture-decisions.md`. A feature declares
  its own keys, the same `module.resource.action` names the backend checks; the base has none. In a screen use
  `hasPermissions(...)` from `:ui`.
- `FeatureRegistry` answers `isVisible`, `visibleFeatureIds` and `activeModules`, and runs the hooks in
  registration order. When each hook runs is described in `data/README.md` (session life cycle). A feature that keeps
  user data on the device deletes it in `onSessionEnded`, for example
  `onSessionEnded = { KoinPlatform.getKoin().get<NoteCache>().clear() }`; a server call at sign-out is a
  `SignOutStep` in the feature's Koin module.
- `FeatureAccess` asks the policy and the permissions for a page, menu entry or slot; both have to agree. Content that is
  open to guests (`GuestAccess`) takes the place of the permissions; everything else is closed for a guest.
- This module has no Compose dependency. The pages, menu entries and slot content of a feature are declared together with
  its `FeatureModule` in one `AppFeature` value of `:navigation`, and that value is installed in
  `composeApp/.../InstalledFeatures.kt`, once for all three apps; see `navigation/README.md`.

Visibility and permissions are an experience concern only. The backend must still authorize every operation.
