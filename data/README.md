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
- `TokenRefresher` runs the refresh outside the request that needed it, on a separate client without the token,
  so it finishes when the screen is gone. A late answer changes nothing once its session is over. What ends a
  session is written in `contracts/README.md`.
- A 426 response opens the `UpdateGate`; the host decides how to present it.

## Log

`AppLog` is the one log of the app. It is silent by default: `AppLog.debug` prints to the console (the Android host sets
it for debuggable builds), and `AppLog.sink` receives every entry, in release builds too. To send errors to a report
service, set the sink in the host before `initKoin`, or once for every platform as the first line of `initKoin` (`:di`):

```kotlin
AppLog.sink = LogSink { level, message, cause -> if (level != AppLog.Level.DEBUG) reports.send(message, cause) }
```

Failing hooks, sign-out steps, token refreshes and secure storage arrive as `WARNING`, unexpected failures of a
request as `ERROR`. Before an entry leaves `AppLog`, credentials, tokens, cookies, e-mail addresses and all query values
of a URL are masked, in the causes too; a cause with a secret arrives as `RedactedException` with the masked stack trace.
The rules know shapes, not meanings: never log response bodies or personal data. Requests are logged only when
`enableNetworkLogging` is on (`:di` ties it to `AppLog.debug`).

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
(state and `scopeId`); it is independent of activities, screens and the language. It checks a stored session once,
and announces three moments through `SessionHooks`, which reach the hooks of every `FeatureModule`:

| Moment | How often | For |
| --- | --- | --- |
| `onStartup` | once per process | preparing the feature |
| `onSignedIn` | once per session (and process), after `onStartup` | loading, registering; cancelled when the session ends |
| `onSessionEnded` | once per session, however it ended | deleting what the feature keeps on the device; no server calls |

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

## Errors

Repositories extend `BaseRepository` and wrap calls in `safeCall`. Failures become
`Result.Error(AppError)`: a kind, the server `code`, the `traceId` and field errors, never text.
The presentation layer maps them to localized text. `AppError.detail` is technical text for logs and a
"copy details" action only. Cancellation is never an error.

Before replacing fixture repositories, decide the OpenAPI version, authentication integration,
and whether the data is tenant-scoped. A tenant ID supplied by a client is only a selector; the backend
must verify membership and scope every protected query. Avoid logging credentials, response bodies
containing sensitive data, or tenant-owned data.
