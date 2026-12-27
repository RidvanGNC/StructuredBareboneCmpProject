# Structured Barebone CMP Project

This template is one Kotlin Multiplatform and Compose application with entry points for Android, iOS
and desktop.

**Web:** there is no web client in this repository. Start from the separate React base,
`BaseReactFrontendProject`; it shares the backend contracts with this template, not UI, navigation,
dependency injection, or data code.

> **iOS is unverified.** The iOS code compiles, but the app has never been built or run, on a simulator or a
> device. The `ios` job in `.github/workflows/ci.yml` does that on a Mac runner; treat iOS as untested
> until that job has passed once, then remove this warning. To switch the job off (macOS minutes cost more),
> set the repository variable `IOS_CI` to `false`.

## Platforms

| Platform | Package | Sign-in tokens are kept in |
| --- | --- | --- |
| Android | APK and AAB | Encrypted file, key in the Android Keystore |
| Windows desktop | MSI (the only desktop package) | File encrypted by Windows (DPAPI) |
| macOS and Linux desktop | None; from Gradle for development, not exercised | **Unencrypted** file only its owner can read |
| iOS | None in the release workflow; unverified | Keychain |

A product for macOS or Linux users needs its own installer and an encrypted token store first; see the
[data guide](../../data/README.md) and the [desktop guide](../../desktopApp/README.md).

## A new product

```bash
scripts\setup.cmd new          # Windows: asks everything, writes a new folder
scripts/setup.sh new           # Linux, macOS
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

Needs git and JDK 17+. The same tool installs, removes and creates modules; see [its guide](../../tools/setup/README.md).

## Quick start

```bash
# Android
gradlew.bat :androidApp:assembleDebug

# Desktop / Windows
gradlew.bat :desktopApp:run
```

Use JDK 17+ for Gradle.

## Demo

The app shows an **Operations Workspace** fixture: packages, workspace metrics, and activity.
The labels are explanatory sample content, not a live tenancy implementation. All samples are in one
module, [`packages/sample`](../../packages/sample/README.md), whose guide says how to remove it; the app and its
tests work without it. See the decision guides before connecting a backend. The demo screens switch
between English and Turkish; the choice is saved on the device (see the localization section of the architecture decisions).

## Key decisions

| Decision | Default | Read before changing |
| --- | --- | --- |
| Tenant mode | Single-tenant base; multi-tenant is opt-in | [tenant architecture](../tenant-architecture.md) |
| Web client | Separate React base (`BaseReactFrontendProject`) | [contracts guide](../../contracts/README.md) |
| Feature delivery | Locally compiled packages enabled by server entitlements | [tenant package guide](../../packages/tenant/README.md) |
| Registration, password and sessions | Optional package, not installed | [account package guide](../../packages/account/README.md) |
| Sign-in with a device key instead of an account | Optional package, not installed; excludes the account package | [device package guide](../../packages/device/README.md) |
| Links that open the app | Off until the build names a host or scheme | [navigation guide](../../navigation/README.md) |
| Images from a server | Optional `:packages:images`, not installed | [images package](../../packages/images/README.md) |
| Shared boundary | OpenAPI contract, not shared client code | [contracts guide](../../contracts/README.md) |

## Versioning and verification

See [VERSIONING.md](../../VERSIONING.md). Before committing, run the tasks listed in
`.github/workflows/ci.yml`.
