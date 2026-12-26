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
a loading state while a stored session is checked, the sign-in screen while signed out, otherwise the
navigation. Sign-in is email and password (`contracts/backend/v1.json`); without a configured API root
(`AppConfig`) there is no sign-in and the screens show fixture data. A session that ends by itself returns the
user to sign-in with a message; a sign-out chosen by the user does not show one. The back stack and the state of
the screens belong to the session and are gone for the next user.

Features are compiled-in `FeatureModule`s in the `:feature` registry. Which of them the user sees is a
`FeatureVisibilityPolicy`: everything by default, the server's entitlements when `:packages:tenant` is added.
Visibility only shapes the experience; the backend authorizes every operation. The base has no permission
keys. Theme and layout: sizes, colors and type styles come from `:theme` tokens, a product sets its colors,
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
  preferences. Changing it sets the process locale and rebuilds the root composition (`key(language)`), so
  nothing keeps text in the previous language and the app does not restart. State never holds formatted
  text: errors are `AppError` data, other messages a code with arguments (`CodedText`), and the UI maps both to
  resources (`ui/README.md`, "Texts by code").
- Numbers, percentages, money and dates go through `rememberValueFormatter()`, relative times through
  `relativeTime()`. They follow the language of the app: with the region of the device while the app follows the
  system language, without a region once the user picks a language in the app ("English" then writes dates as in the
  United States). On a device whose language the app does not have, texts and formats are both English.
- A text with a count is a `<plurals>` resource with every form its language needs.
- To add a language: add an `AppLanguage` entry, add a `values-<tag>/strings.xml` next to every
  `values/strings.xml`, its name in every language file and its plural forms in `PLURAL_FORMS` of
  `composeApp/src/jvmTest/.../LocalizationRulesTest.kt`. The tests there fail when a file, key, placeholder or plural
  form is missing or when a composable contains a string literal.
- Android and desktop read the process locale (`Locale.getDefault()`) when resources are resolved. iOS
  reads the app language at process start, so an iOS change needs a restart (unverified, no Mac available).
