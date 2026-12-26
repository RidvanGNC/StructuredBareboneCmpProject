# Data module

`data` owns Ktor client configuration and CMP repository implementations. It is not an
authorization authority.

## HTTP client

`createHttpClient(HttpClientOptions)` builds the shared client: lenient JSON, timeouts, the
`X-Client-Version` header (`AppInfo`), retries for idempotent requests only, the session token with a
single-flight refresh, and a validator that turns failed responses into
`ServerException` carrying the parsed `ProblemDetails`. See `contracts/README.md` for the rules.

- Token handling goes through `TokenProvider`. `TokenStorage` is the real implementation: tokens are
  kept in the `SecureKeyStore`, `Settings` only holds the non-secret "a session exists" flag
  and the session number.
  `InMemoryTokenProvider` is for tests only.
- `SessionAuth` adds the token instead of Ktor's `Auth` plugin, which caches it beyond a sign-out and answers
  the challenge of any server with it. The token is read for every request and goes only below the API root;
  a request started by one user never carries the token of the next.
- `TokenRefresher` runs the refresh of the `SessionMethod` outside the request that needed it, on a separate client without the token,
  so it finishes when the screen is gone. A late answer changes nothing once its session is over. What ends a
  session is written in `contracts/README.md`.
- A 426 response opens the `UpdateGate`; the host decides how to present it.
- Logging is off unless `AppLog.debug` and `enableNetworkLogging` are on; `Authorization` is masked.

## Secure storage

`SecureKeyStore` keeps small secrets under operating-system protection; an unreadable entry is `null`,
never an exception, and the user simply signs in again.

| Platform | Protection | Status |
| --- | --- | --- |
| Android | AES-256-GCM, key generated in the Android Keystore; the encrypted file is excluded from backups | Verified on an emulator |
| Windows desktop | DPAPI, user scope, one file per key in `%APPDATA%\<applicationId>` | Verified by tests |
| Other desktop | File restricted to its owner (0600); weaker, for development | Not exercised |
| iOS | Keychain, this device only, while unlocked | Unverified until the `ios` CI job has passed once (`IosSecureKeyStoreTest`) |

On desktop the folder and the preferences node are named after the application id (`DesktopIdentity`,
`DesktopStorage`), so two products on one computer never share a session; `desktopApp/README.md` describes who takes
over data from before this rule. Android and iOS separate apps themselves.

## Session life cycle

`SessionManager` is the one process-wide owner of the session. The app shell starts it and shows its `session`
(state and `scopeId`); it is independent of activities, screens and the language. It checks a stored session once
(for a limited time, `AppConfig.sessionCheckWaitMillis`; then the app opens and the check goes on),
and announces three moments through `SessionHooks`, which reach the hooks of every `FeatureModule`:

| Moment | How often | For |
| --- | --- | --- |
| `onStartup` | once per process | preparing the feature |
| `onSignedIn` | once per session (and process), after `onStartup` | loading, registering; cancelled when the session ends |
| `onSessionEnded` | once per session, however it ended | deleting what the feature keeps on the device; no server calls |

`CurrentUser` holds who is signed in: id, email, display name, confirmed address, roles and permissions, as one
observable `UserState`. `SessionManager` loads it once per session, together with the check of a stored one, and empties
it before anybody else gets in; an answer about an earlier session is dropped. Screens observe it and never request the
profile themselves. `refresh()` asks again; when that fails, the loaded profile stays. If the first load fails because
the server cannot be reached, it is repeated in the background with growing pauses, for up to two hours.

`ConnectivityMonitor` (Koin, only with a backend) tells whether the server is reachable: `online` is null until the first
probe has an answer. It probes only while something calls `run()`; in the base that is the optional offline notice.

A failing hook is logged and stops neither the others nor the app. The hooks of a moment run one after the other,
so a hook has to return: work that goes on belongs in a scope of the feature. The next user gets in only after the clean-up.

A sign-out first runs every `SignOutStep`: server calls that need a valid session, such as unregistering a device.
They run in ascending `order` (default 0; steps with the same number in no particular order), the base's own
`RevokeSessionStep` last; each is time-limited, so an offline device is never stuck. Then the tokens are cleared,
always, and `onSessionEnded` follows. A session that expires or is rejected skips the steps. Koin replaces a
definition of the same type, so register every step under its own name:

```kotlin
factory<SignOutStep>(named("push-token")) { UnregisterPushStep(get()) }
```

### Another way to sign in

The base signs in with email and password (`AccountSessionMethod`, `:screen:login`). A package with another kind of
sign-in, such as a device key, replaces these definitions in its Koin module and leaves the base unchanged:

| Definition | What it does |
| --- | --- |
| `single<SessionMethod>` | gets a new access token, says which refusal ends the session, revokes at sign-out |
| `single<UserRepository>` | says who is signed in (`profile()`); without an email address it returns an empty one |
| `single { SignInContent { ... } }` (`:screen:login`) | the sign-in screen; it opens the session with `TokenProvider.save` |

The "refresh token" is a secret only the method understands. The backend's `Devices` module (`--auth devices`) has no
refresh token but a device key that `POST /devices/token` exchanges for an access token: such a method stores device id
and key as the refresh token and returns it unchanged. `DeviceSignInTest` in `:composeApp` is a complete example with a
fake server; the package itself is not part of the template.

## Errors

Repositories extend `BaseRepository` and wrap calls in `safeCall`. Failures become
`Result.Error(AppError)`: a kind, the server `code`, the `traceId` and field errors, never text.
The presentation layer maps them to localized text. `AppError.detail` is technical text for logs and a
"copy details" action only. Cancellation is never an error.

`SampleAuthRepository` stands in for the account endpoints when the app has accounts but no backend. Register another
`SampleAccounts` in Koin to try the roles and permissions of a feature.

Before replacing fixture repositories, decide the OpenAPI version, authentication integration,
and whether the data is tenant-scoped. A tenant ID supplied by a client is only a selector; the backend
must verify membership and scope every protected query. Avoid logging credentials, response bodies
containing sensitive data, or tenant-owned data.
