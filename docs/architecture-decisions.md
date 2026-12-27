# Architecture decision guide

Answer these before adding a product feature. Record the result in the product repository or issue;
the template must not silently decide them for a consuming team.

1. Is this product single-tenant, multi-tenant, or a single-tenant product that may migrate later?
2. Which clients need the feature: CMP, the separate web base, or both? What is shared: contract, business rule, or
   only product language?
3. Is the feature always shipped, entitlement-controlled, or an experiment? Is it safe to remove?
4. What backend API version owns authorization and data isolation? Does an OpenAPI contract exist?
5. Which user roles, audit events, retention rules, and failure states are required?

Do not call a remote package manifest executable code. Client packages are compiled into releases;
the server only grants access to known features.

## Error model

Failed API responses are problem documents (RFC 9457) with a stable `code` and a `traceId`; successful
responses are unwrapped. Below the presentation layer an error is data only (`AppError`: kind, code,
status, trace id, field errors) and never carries user-visible text, so changing the language does not
leave stale text in state. The UI maps kinds and codes to localized text. See `contracts/README.md`.

## Session and secrets

Tokens are stored only in the platform `SecureKeyStore`; `Settings` (plain text) holds just the
"a session exists" flag and the session number. An entry that cannot be decrypted ends the session instead of failing, and
the user signs in again. `SessionManager` owns the session for the whole process: on a sign-out the server steps
run first (time-limited, best effort), then the tokens go, then every feature cleans up locally. A refresh token
the server rejects ends the session without the server steps; a temporary failure never ends it. The token is
sent only to the configured API root. Details and platform status: `data/README.md`.

## App shell and features

The shell (`composeApp/App.kt`) decides what the user sees: the update screen when the server answered 426,
a loading state while a stored session is checked, the sign-in screen while signed out and not let in as a guest,
otherwise the navigation. A guest opens the sign-in screen over the navigation (see "Guest access"). Sign-in is email
and password (`contracts/backend/v1.json`); whether there is one is described below. Registration, password reset and
the account pages are the optional package `:packages:account`. For a backend that knows devices instead of accounts,
`:packages:device` replaces the sign-in screen with a pairing screen; an app has one of the two.
A session that ends by itself returns the user to sign-in with a message; a sign-out chosen by the user does not show
one. The back stack and the state of the screens belong to the session and are gone for the next user.

The start waits for the check of a stored session for `AppConfig.sessionCheckWaitMillis` (3 seconds) at most. After
that the app opens and the check goes on; when the server then refuses the session, the user is signed out with the
message. Until the server has answered, screens may be empty and permission-controlled parts stay hidden.
What the user has opened by then stays when the answer arrives, unless the start page turns out to be closed for them.

A line that says the server cannot be reached is available and off by default: `offlineNotice=true` (or
`APP_OFFLINE_NOTICE`). It probes the server every 30 seconds, less often while it is unreachable, and only while the app
is on the screen. A server that does not answer a probe within 10 seconds counts as unreachable.

### Data source and accounts

Two separate build settings, the same on Android, desktop and iOS, end up in `AppConfig`:

- `apiBaseUrl` (or `APP_API_BASE_URL`): the backend. Empty means local fixture data.
- `accountMode` (or `APP_ACCOUNT_MODE`): `none`, `optional` or `required`. Empty means `required` with a backend and
  `none` without one.

| | `none` | `optional` | `required` |
| --- | --- | --- | --- |
| Backend | no sign-in, no token is sent | guests see what the server opens to them; `required` while it opens nothing | only the sign-in screen until signed in |
| Local | no sign-in | a sample guest setting and sample accounts | as above, with sample accounts |

Both can stand in `gradle.properties`, together with the language the app starts in (`defaultLanguage`).

Sample accounts (`SampleAccounts`) are made up, need no network and live in memory; the sign-in screen lists them with
their passwords. They exist in debug builds only: a release build without a backend has no accounts, whatever the
setting says. "Debug" is what the build itself reports: the debuggable flag on Android, a start from Gradle on
desktop, Xcode's Debug configuration on iOS.

### Guest access

Off by default. It takes `accountMode=optional` and a server that answers `GET {apiPrefix}/guest-access` with
`enabled: true` (`contracts/common.openapi.yaml`). The server decides what is open and enforces it; the app only follows.
**Waiting for the backend (BE-01):** no released backend has this endpoint yet, so `optional` shows the sign-in screen.

- **Setting.** It lists contents with a key, a level (`preview` or `full`) and optional limits. Content that is not
  listed, or has an unknown level, is closed. The app loads it when it starts and after every session that ends,
  and waits `AppConfig.sessionCheckWaitMillis` at most. A late, failed or unreadable answer means closed; it is
  not repeated until the next of these moments. While closed, a signed-out user sees the sign-in screen as with `required`.
- **Who sees what.** Pages, menu entries and slots name their content key (`guestContent`). A part without a key needs an
  account; home and profile are declared `OPEN_TO_GUESTS`. Open content is also shown to a signed-in user without the
  permission, because signing in must not take anything away. A guest who opens a closed page is asked to sign in.
- **Signing in.** The sign-in screen opens over the page and can be cancelled. Afterwards the same page is open with its
  back stack, and what was loaded for the guest is loaded again. The start page of the guest stays until the next start.
  A sign-out drops everything and returns to the guest state.
- **Limits are no errors.** A list that ends at the server's record limit says "sign in to see more".
<!-- setup:if tenant -->
- **With `:packages:tenant`** a guest who signs in opens or chooses a tenant first and then finds the same page. The
  entitlements apply to guests too. Nobody's entitlements are empty, so features controlled
  by them stay closed until the backend defines guests per tenant.
<!-- setup:end -->

In code: `GuestAccess` in `data/README.md`, "Guests" in `navigation/README.md`.

### Links

Off by default. `linkHost` (https) and `linkScheme` let links open the pages that features declare. A link is untrusted
input: it opens a page the user may see and does nothing else. The shell keeps it while nobody is signed in and forgets it
when a user signs out. Rules and set-up: "Links" in `navigation/README.md`.

### Features

Features are compiled-in `FeatureModule`s in the `:feature` registry. Which of them the user sees is a
`FeatureVisibilityPolicy`: everything by default, the server's entitlements when `:packages:tenant` is added.
Visibility only shapes the experience; the backend authorizes every operation.

What the signed-in user may do comes with the profile (`GET /identity/me`): roles and permission keys. The base defines
no key of its own. A feature declares the keys it needs and the base evaluates them (`UserPermissions`), in addition to
the visibility policy:

- With accounts, a declared permission is held only when the server named it. Until the profile is loaded, and for a
  guest, it is not held.
- Without accounts nobody could hold or lack it, so it hides nothing.
- The profile is loaded once per session. After a change on the server it follows when the user refreshes the profile
  page, or when a feature calls `CurrentUser.refresh()`, for example after a 403. No request triggers it by itself.

Theme and layout: sizes, colors and type styles come from `:theme` tokens, a product sets its colors,
corners and font in `AppBrand` only, and the layout switches between a bottom bar (phones) and a side rail
(wide windows).

A feature is one `AppFeature` value in `installedFeatures`, which Android, desktop and iOS share: Koin modules, hooks,
pages, menu entries, start page and slot content. The pages of the template are declared in the same way, so a product
can replace or hide them. An incomplete registration stops the app at start and fails the tests. See
`navigation/README.md`.

## Localization

User-visible text is never written in code. It lives in Compose Resources
(`composeResources/values/strings.xml` for English, `values-<tag>/strings.xml` for each other language,
next to the module that uses it).
Only values that do not change with the language (keys, ids, header names, timeouts) are `const val`.

- The language choice (`AppLanguage`: system default, English, Turkish) is stored in the device
  preferences. Until the user picks one, `defaultLanguage` (or `APP_DEFAULT_LANGUAGE`) decides; empty follows the device.
  On Android the app also follows a new device language, and the language chosen for it in the system settings (Android 13
  and later), without a new start; on desktop a new system language takes effect with the next start.
  Changing the choice sets the process locale and rebuilds the root composition (`key(language)`), so
  nothing keeps text in the previous language and the app does not restart. State never holds formatted
  text: errors are `AppError` data, other messages a code with arguments (`CodedText`), and the UI maps both to
  resources (`ui/README.md`, "Texts by code").
- Numbers, percentages, money and dates go through `rememberValueFormatter()`, relative times through
  `relativeTime()`. They follow the language of the app: with the region of the device while the app follows the
  system language, without a region once the user picks a language in the app ("English" then writes dates as in the
  United States). On a device whose language the app does not have, texts and formats are both English.
- A text with a count is a `<plurals>` resource with every form its language needs.
- To add a language: add an `AppLanguage` entry, add a `values-<tag>/strings.xml` next to every
  `values/strings.xml`, its name in every language file, its tag in
  `androidApp/src/main/res/xml/locales_config.xml` (the system settings) and its plural forms in `PLURAL_FORMS` of
  `composeApp/src/jvmTest/.../LocalizationRulesTest.kt`. The tests there fail when a file, key, placeholder or plural
  form is missing or when a composable contains a string literal.
- Android and desktop read the process locale (`Locale.getDefault()`) when resources are resolved. iOS
  reads the app language at process start, so an iOS change needs a restart (not tried on a simulator or a device yet).
