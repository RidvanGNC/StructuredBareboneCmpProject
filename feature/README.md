# Feature registry

Features are compiled into the app. A `FeatureModule` describes one: id, version, the feature ids it
offers, the Koin modules it needs and `onStartup` / `onSignedIn` / `onSessionEnded` hooks. Nothing is downloaded or executed
at run time; the server can only change which compiled features the user may see.

- `FeatureVisibilityPolicy` decides visibility. The base template uses `AllFeaturesVisible`. A product
  with entitlements registers its own `FeatureVisibilityPolicy` in Koin; the optional `:packages:tenant`
  provides `EntitlementVisibilityPolicy`, which shows only features the server granted. A policy that
  depends on changing state also emits on `changes`, so the menu follows it.
- `FeatureRegistry` answers `isVisible`, `visibleFeatureIds` and `activeModules`, and runs the hooks in
  registration order. When each hook runs is described in `data/README.md` (session life cycle). A feature that keeps
  user data on the device deletes it in `onSessionEnded`, for example
  `onSessionEnded = { KoinPlatform.getKoin().get<NoteCache>().clear() }`; a server call at sign-out is a
  `SignOutStep` in the feature's Koin module.
- `UserPermissions` answers for the permissions a feature declares. `FeatureAccess` asks the policy and the permissions;
  both have to agree. While no `UserPermissions` is registered in Koin, whatever declares a permission stays hidden.
- This module has no Compose dependency. The pages, menu entries and slot content of a feature are declared together with
  its `FeatureModule` in one `AppFeature` value of `:navigation`, and that value is installed in
  `composeApp/.../InstalledFeatures.kt`, once for all three apps; see `navigation/README.md`.

Visibility is an experience concern only. The backend must still authorize every operation.
