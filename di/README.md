# Dependency injection

The base Koin module wires only what the base itself needs. An optional package is one entry in `installedFeatures`
(`scripts/setup.* module add <name>`, see `navigation/README.md`), and `startApp` registers its Koin modules. A host passes
only what it alone knows, such as the Android context or the `DesktopIdentity`, and never calls `initKoin` (`ModuleRulesTest`).

Do not turn an optional package into a base dependency merely to simplify a demo: answer the decision gates in
`AGENTS.md` first.

`platformModule` provides the preferences store (`Settings`: Android SharedPreferences, JVM
`java.util.prefs`, iOS `NSUserDefaults`) and the `SecureKeyStore` (Android Keystore, Windows DPAPI,
iOS Keychain); the iOS actuals are unverified. Preferences are plain text on every platform: never keep
tokens, keys or other secrets there. A JVM host must register a `DesktopIdentity`, which names both stores
(see `desktopApp/README.md`).

The common module registers `TokenProvider` (`TokenStorage`; in memory without server accounts), `SessionMethod` (`AccountSessionMethod`), `SessionManager` and `SessionCleaner`, which receives
every `SignOutStep` registered in Koin. Each step needs its own `named(...)` qualifier, otherwise Koin replaces
one with the other (`ModuleRulesTest`); see `data/README.md`.
