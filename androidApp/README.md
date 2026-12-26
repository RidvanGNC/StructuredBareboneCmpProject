# Android entry point

`androidApp` is the Android application module: manifest, launcher resources, `Application` and
`Activity`. Shared UI and logic live in `:composeApp` and the modules it depends on.

Android Gradle Plugin 9 does not allow the application plugin and the Kotlin Multiplatform plugin in
one module. Kotlin Multiplatform modules therefore use `com.android.kotlin.multiplatform.library`,
applied with the shared settings by `id("kmp-library")` (`build-logic`), and configure Android inside
`kotlin { android { ... } }`. A module that ships Android resources
(`src/androidMain/res`) must set `androidResources { enable = true }`.

Build: `gradlew.bat :androidApp:assembleDebug`.

## Configuration

- Backend: `-PapiBaseUrl=https://...` or the `APP_API_BASE_URL` environment variable sets the API root
  (`BuildConfig.API_BASE_URL`). Without it the app runs on fixture data.
- Update page: `-PupdateUrl=https://...` or `APP_UPDATE_URL`, the store or download page that the "update required"
  screen opens (`BuildConfig.UPDATE_URL`). Without it the screen has no button. An address without `https` fails the
  build, also `market://`: use the https page of the app in the store, which the phone opens in the store app.
- Accounts: `-PaccountMode=none|optional|required` or `APP_ACCOUNT_MODE`; see "Data source and accounts" in
  `docs/architecture-decisions.md`. `./gradlew :androidApp:installDebug -PaccountMode=required` without an address
  opens the app with sample accounts; a build that is not debuggable ignores them.
- Offline notice: `-PofflineNotice=true` or `APP_OFFLINE_NOTICE`; off by default.
- Launcher label and application id: `app.name` and `app.id` in `gradle.properties`, or `productName` and
  `applicationId` of the optional brand file (see "Branding" in `AGENTS.md`).
- The encrypted token file (`secure_store`) is excluded from backups (`res/xml`), because its key never
  leaves the device.

## Backend on your computer

A debug build may use plain `http`, but only to these addresses (`src/debug/res/xml`). The backend template
listens on port 5080 in development; use your own port otherwise.

```bash
# Emulator: 10.0.2.2 is the computer
./gradlew :androidApp:installDebug -PapiBaseUrl=http://10.0.2.2:5080

# Phone on USB: forwards the phone's own port 5080 to the computer; repeat after reconnecting the cable
adb reverse tcp:5080 tcp:5080
./gradlew :androidApp:installDebug -PapiBaseUrl=http://localhost:5080

# Desktop
./gradlew :desktopApp:run -PapiBaseUrl=http://localhost:5080
```

A release build refuses every `http` address, so it needs a backend with `https`. `checkReleaseRejectsHttp` checks
the merged release manifest and runs with every `assembleRelease` and `bundleRelease`. A product that adds its own
network security config to the release (for example for certificate pinning) has to extend that check.

## Release build

`gradlew.bat :androidApp:assembleRelease :androidApp:bundleRelease` produces the APK and the AAB. The
release build runs R8 with resource shrinking (`proguard-rules.pro`; add a rule only for a failure a
release run actually showed) and writes the mapping file to `build/outputs/mapping/release/mapping.txt`;
keep it, because it is the only way to read a release crash report.

Signing comes from the environment, never from the repository: `ANDROID_KEYSTORE_FILE`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` (or the Gradle properties
`android.keystore.file`, `android.keystore.password`, `android.key.alias`, `android.key.password`).
Without a keystore the build is unsigned. The signing key and the application id belong together: a
different key cannot update an installed app. The whole flow is in `docs/release.md`.

A product's own launcher icons go in a directory of res-style folders (`mipmap-*/ic_launcher*`) named by
the brand key `androidIconDir`; they replace the template icons.
