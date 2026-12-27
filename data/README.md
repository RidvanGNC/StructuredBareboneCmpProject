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
- A package adds a header of its own to the requests of the signed-in user with a `SessionHeader` in Koin (under its own
  name). It goes where the token goes, is read when the request starts, keeps its value when the request is repeated,
  and is told about a 403. `withoutSessionHeaders()` leaves it out of a single request; the sign-out on the server uses
  this, because it must succeed whatever a header says. The base registers none; `:packages:tenant` sends `X-Tenant-Id`
  this way.
- `TokenRefresher` runs the refresh of the `SessionMethod` outside the request that needed it, on a separate client without the token,
  so it finishes when the screen is gone. A late answer changes nothing once its session is over. What ends a
  session is written in `contracts/README.md`.
- The version goes only to addresses below the API root, not to a server that a redirect names, and only a 426 from
  there counts. A 426 response opens the `UpdateGate`; the app shell shows the update screen, whose button opens
  `AppConfig.updateUrl`.
- The backend sends amounts as JSON numbers. A DTO reads and writes them with `DecimalNumberSerializer`, which keeps every
  digit, and a repository makes `Money` of them.

## Records with a version

The backend refuses a change of a versioned record that does not name the version the user has seen. The version is
the `ETag` of the answer; it goes back unchanged, quotes included, as `If-Match`:

```kotlin
suspend fun load(id: String): Result<Versioned<Item>> = safeCall { httpClient.get(config.url("/catalog/items/$id")).versioned() }

suspend fun update(id: String, change: ItemChange, seen: RecordVersion): Result<Versioned<Item>> = safeCall {
    httpClient.put(config.url("/catalog/items/$id")) {
        ifMatch(seen)
        contentType(ContentType.Application.Json)
        setBody(change)
    }.versioned()
}
```

- 412, and the 409 `persistence.concurrency_conflict`, become `ErrorKind.VERSION_CONFLICT`. Show
  `VersionConflictCard` (`:ui`), whose button loads the record again. 428 means that the app forgot `ifMatch`; it is a
  defect of the app and stays `UNEXPECTED`.
- A request with `If-Match` is never repeated after a lost answer, because the repetition would report a conflict with
  the user's own change. If the user saves again after a lost answer, that conflict can appear; loading the current
  record then shows the change. After a 401 the request is repeated once with the new token: the server did not carry it out.
- `CatalogItemRepository` in `src/jvmTest` is the complete example, checked against the contract copy.
- `src/contractTest` holds the reader of the contract copy and a server built from it. A module with a repository of its own
  adds the folder to its `jvmTest` sources, as `:packages:account` does.

## Creating a record once

`IdempotentCreation` lets the user press "create" again after a lost answer. A view model keeps one per form:

```kotlin
private val creation = IdempotentCreation()

fun submit() = viewModelScope.launch { val result = creation.run(form) { key -> repository.create(form, key) } }
```

The repository sends the key with `idempotencyKey(key)`. The key stays the same until a definite answer (success or a
refusal such as 400, 409 or 422), also after a timeout, a network failure, 401, 429 and 5xx; other content gets a new key.
While the server still works on an earlier attempt (`request.idempotency_in_progress`) the call waits as `Retry-After`
asks, 30 seconds in total. The first argument has to be everything the request sends, as a value with `equals`. The key
lives in the view model only, and the server remembers it for 24 hours by default.

## Log

`AppLog` is the one log of the app. It is silent by default: `AppLog.debug` prints to the console (the Android host sets
it for debuggable builds), and `AppLog.sink` receives every entry, in release builds too. To send errors to a report
service, set the sink in the host before `startApp`, or once for every platform as the first line of `initKoin` (`:di`):

```kotlin
AppLog.sink = LogSink { level, message, cause -> if (level != AppLog.Level.DEBUG) reports.send(message, cause) }
```

Failing hooks, sign-out steps, token refreshes and secure storage arrive as `WARNING`, unexpected failures of a
request as `ERROR`. Before an entry leaves `AppLog`, credentials, tokens, cookies, e-mail addresses and all values in
the query and the fragment of a URL are masked, in the causes too; a cause with a secret arrives as `RedactedException` with the masked stack trace.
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
over data from before this rule. Android and iOS separate apps themselves. A store belongs to one process at a time, which
the desktop app ensures ("open only once" in `desktopApp/README.md`).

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

### Guests

`GuestAccess` (Koin) holds what the server opens to users without an account; the rules are in "Guest access" in
`docs/architecture-decisions.md`. `SessionManager` loads it before it lets a guest in (`SessionState.GUEST`). A guest has
the `scopeId` of the session that signing in would open, so the open pages stay on a sign-in and go on a sign-out.

A view model reads the limits of its content and loads again once the guest has signed in, because its page stays open:

```kotlin
val preview = guests.previewFlow("catalog.items").stateIn(viewModelScope, SharingStarted.Eagerly, null)
init { guests.signedIn.onEach { items.refresh() }.launchIn(viewModelScope) }
```

A feature that has to settle something between signing in and the pages registers a `SessionGate`. Until it names the
session, `GuestAccess` answers as for a guest, so `signedIn` means that the pages may load. `:packages:tenant` does this.

`preview` is null for a signed-in user; `preview?.maxRecords != null` means that the list ends early. The server refuses a
record beyond the limit with 401 `auth.guest_limit`. Without a backend, in debug builds only, `SampleGuestAccess` opens what
the features register for it, each under its own name:

```kotlin
single(named("catalog.items")) { GuestContent("catalog.items", GuestLevel.PREVIEW, maxRecords = 40) }
```

<!-- setup:if sample -->
Example: `WorkspaceViewModel` in `packages/sample`.
<!-- setup:end -->

### Hooks and sign-out steps

A failing hook is logged and stops neither the others nor the app. The hooks of a moment run one after the other,
so a hook has to return: work that goes on belongs in a scope of the feature. The next user gets in only after the clean-up.

A sign-out first runs every `SignOutStep`: server calls that need a valid session, such as unregistering a device.
They run in ascending `order` (default 0; steps with the same number in no particular order), the base's own
`RevokeSessionStep` last; each is time-limited, so an offline device is never stuck. Then the tokens are cleared,
always, and `onSessionEnded` follows. The sign-out counts from its first moment: an app that is closed while the steps
run starts signed out (`TokenProvider.beginSignOut`). The server may then not have been told, and `onSessionEnded` is
not repeated, so a feature names what it keeps on the device after the session number, which is never used again.
A session that expires or is rejected skips the steps. Koin replaces a definition of the same type, so register every
step under its own name:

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
and key as the refresh token and returns it unchanged.
<!-- setup:if device -->
The optional package `:packages:device` does exactly that and is the example to read (`packages/device/README.md`).
<!-- setup:end -->

## Errors

Repositories extend `BaseRepository` and wrap calls in `safeCall`. Failures become
`Result.Error(AppError)`: a kind, the server `code`, the `traceId`, field errors and the waiting time the server asks
for (`retryAfterSeconds`, from `Retry-After`), never text. An unknown host name counts as "server unreachable".
The presentation layer maps them to localized text. `AppError.detail` is technical text for logs and a
"copy details" action only. Cancellation is never an error.

`SampleAuthRepository` stands in for the account endpoints when the app has accounts but no backend. Register another
`SampleAccounts` in Koin to try the roles and permissions of a feature.

Before replacing fixture repositories, decide the OpenAPI version, authentication integration,
and whether the data is tenant-scoped. A tenant ID supplied by a client is only a selector; the backend
must verify membership and scope every protected query. Avoid logging credentials, response bodies
containing sensitive data, or tenant-owned data.
