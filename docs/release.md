# Release

`.github/workflows/release.yml` builds the files listed under "Produced files", writes SHA-256 sums
and opens a **draft** GitHub release. A person reads the draft and publishes it. iOS is not part
of it.

The workflow only produces files. Where an app is distributed and where it downloads updates from, hosting and store
upload belong to the product repository.

## How a product uses it

<!-- setup:if template -->
This repository only offers the workflow: GitHub Actions is switched off here, so nothing is built or released from it.

A product repository is created with `scripts/setup.* new`.
<!-- setup:end -->
The product repository keeps its own secrets. A brand file is needed only when one repository builds several products.
It can run the workflow directly (tag or manual run) or call it from its own workflow:

```yaml
jobs:
  release:
    permissions:
      contents: write
    uses: ./.github/workflows/release.yml
    with:
      version: "1.4.0"
      brand_file: branding/product.properties
    secrets: inherit
```

The call needs `contents: write`: the workflow creates the draft release, and a called workflow never gets more rights than its caller.

| Trigger | Version name |
| --- | --- |
| Push of a tag `v1.2.3` (`v1.2.3-rc.1` is marked as a pre-release) | the tag without `v` |
| Manual run or `workflow_call` | the `version` input (SemVer, no `v`) |

The version code is the run number (`GITHUB_RUN_NUMBER`), as in `VERSIONING.md`. A version that is not
SemVer stops the run before anything is built. The CI workflow (`ci.yml`) runs first and must pass,
its `ios` job included; a product without iOS sets the repository variable `IOS_CI` to `false`.

## Produced files

<!-- setup:if android -->
- `app-<version>.apk` from `:androidApp:assembleRelease` (R8 and resource shrinking on)
- `app-<version>.aab` from `:androidApp:bundleRelease`
- `mapping-<version>.txt`: R8 mapping, needed to read release crash reports
<!-- setup:end -->
<!-- setup:if desktop -->
- `app-<version>.msi` from `:desktopApp:packageReleaseMsi` (ProGuard off)
<!-- setup:end -->
- `SHA256SUMS.txt`: the sums of the `app-*` files

Release builds log nothing: `AppLog.debug` is on only in a debuggable Android app, and `AppLog.sink` is empty until a
product adds one, for example for error reports (`data/README.md`).

## Brand file

Pass the path of a properties file as `brand_file` (relative to the repository root); without it the
defaults in `gradle.properties` are used. Keys are listed in `gradle/brand.gradle.kts` and
`gradle/brand.properties.example`.

<!-- setup:if desktop -->
The MSI needs `desktop.upgradeUuid` in `gradle.properties`, or `upgradeUuid` here when the brand has an `applicationId` of its own:
generate one UUID per product and never change it, or Windows treats later releases as a different product.
<!-- setup:end -->
<!-- setup:if android -->
The application id and the Android signing key belong together for the life of the app.
<!-- setup:end -->

## Secrets and variables

Set these in the product repository (never in the template, never in files):

| Name | Kind | Purpose |
| --- | --- | --- |
| `APP_API_BASE_URL` | variable | backend root URL; empty means `apiBaseUrl` in `gradle.properties`, and without that the app has no sign-in and runs on fixture data |
| `APP_UPDATE_URL` | variable | https page the "update required" screen opens, the same for every file of the run; empty means `updateUrl` in `gradle.properties`, and without that there is no button; another scheme fails the build |
| `APP_ACCOUNT_MODE` | variable | `none`, `optional` or `required`; empty means `accountMode` in `gradle.properties`, and without that required with a backend |
| `APP_OFFLINE_NOTICE` | variable | `true` shows a line while the server cannot be reached; empty means `offlineNotice` in `gradle.properties`, and without that `false` |
| `APP_LINK_HOST`, `APP_LINK_SCHEME`, `APP_LINK_PATHS` | variable | Links that open the app, see "Links" in `navigation/README.md`; empty means `linkHost`, `linkScheme` and `linkPaths` in `gradle.properties`, and without a host or scheme the app takes no links |
| `APP_DEFAULT_LANGUAGE` | variable | language until the user picks one; empty means the value in `gradle.properties`, or the device |
| `IOS_CI` | variable | `false` switches the macOS job of `ci.yml` off |

<!-- setup:if android -->
Android releases are signed with two kinds of secrets: `ANDROID_KEYSTORE_BASE64`, the release keystore in base64, and its
credentials `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`. Without the keystore the APK and AAB
are built unsigned (the run prints a warning); an unsigned APK cannot be installed.
<!-- setup:end -->

<!-- setup:if desktop -->
Windows sees a pre-release and its final version (`1.2.3-rc.1` and `1.2.3`) as the same version: uninstall the first before
installing the second, or give the final one a higher number.

The MSI is not code-signed; Windows SmartScreen warns about unsigned installers until a signing certificate is added to the
workflow.
<!-- setup:end -->

<!-- setup:if template -->
## Verified and not verified

Checked locally: the signed release APK and AAB (application id, version, label, signature, icons from the
brand directory); the release app on an Android 14 emulator against a mock backend (sign-in, wrong
password, profile, language change) with R8 on; the MSI properties (product name, version, publisher,
upgrade code, per-user, shortcuts); the packaged desktop app starting; the MSI refusing to build without
`upgradeUuid`. Not checked: the workflow itself on GitHub, installing the MSI, a Play Store upload, iOS.
<!-- setup:end -->
