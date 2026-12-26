# CMP application guide

`composeApp` is the shared Compose library (Android, JVM, iOS). `androidApp` owns the Android
application, `desktopApp` owns the desktop window and `iosApp` owns the native iOS wrapper. The Operations Workspace screen is fixture content only.

`App()` is the app shell: theme and language (changing the language rebuilds the UI but keeps the
current screen and what was entered), the update gate (HTTP 426 blocks the app with `UpdateRequiredScreen`), the sign-in gate and the message strip, around
the navigation. `OfflineNotice` can add a line while the server is unreachable (`AppConfig.offlineNotice`, off by default).
Every host starts the shared code with `startApp`, which takes its features from
`InstalledFeatures.kt`; `App()` shows the pages of the same value (see `navigation/README.md`). The tests in `src/jvmTest`
check the structure (`ModuleRulesTest`), the localization and style rules, and drive the shell with a
fake backend (`AppFlowTest`, which also writes screenshots to `build/ui-shots`; `SessionLifecycleTest` for hooks and
sign-out steps with the real Koin modules; `GuestAccessTest` for guests; `FeaturePagesTest` for an example feature, sub pages and the way back; `InstalledPackagesTest`
for the account, tenant and images packages together, which the app itself does not install).
`src/appTest` holds what such a test needs, also in a package (add the folder to its `jvmTest` sources): `TestMain` as main
dispatcher, which waits at the end until the app has let go of it, and `RecreatableHost` for rotation and process death.

The back stack, the view models and the saved state of the screens belong to `Session.scopeId`, and to the scope of the
`AppGate` if a feature registers one: they are dropped when either changes (sign-out, another user, another tenant) and
kept while both stay the same (language, a guest who signs in, also when the gate names its first scope then; `PageOwner`).
View models requested in `App()` itself, above that scope, live as long as the window.

Before adding a feature, decide its target set, whether the UI is shared Compose or native, its API
contract, and whether it belongs to an optional package. Keep `:packages:tenant` opt-in unless the
host product has explicitly selected tenant-aware operation.
