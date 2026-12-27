# Desktop entry point

`desktopApp` owns only the JVM window and native distribution packaging. Shared CMP UI and logic are
reused through `:composeApp`; desktop-specific behavior belongs in JVM source sets.

Before enabling an optional feature package, confirm that it supports JVM and that its backend/auth
integration works on desktop.

## Configuration

The build writes what the app has to know into `desktop/app.properties` inside the jar (`AppProperties`):

- Backend: `-PapiBaseUrl=...` or `APP_API_BASE_URL`; without it the app runs on fixture data.
  For a backend on this computer: `./gradlew :desktopApp:run -PapiBaseUrl=http://localhost:5080`.
- Update page: `-PupdateUrl=https://...` or `APP_UPDATE_URL`, the download page that the "update required" screen
  opens. Without it the screen has no button; an address without `https` fails the build.
- Accounts: `-PaccountMode=none|optional|required` or `APP_ACCOUNT_MODE`; see "Data source and accounts" in
  `docs/architecture-decisions.md`. `./gradlew :desktopApp:run -PaccountMode=required` without an address opens the app
  with sample accounts. Only the Gradle run tasks allow them (`app.debugBuild`); a packaged app ignores them.
- Links that open the app: `linkScheme`; off by default. See below.
- Offline notice: `-PofflineNotice=true` or `APP_OFFLINE_NOTICE`; off by default.
- Window title and application id: `app.name` and `app.id` in `gradle.properties`, or `productName` and
  `applicationId` of the optional brand file (see "Branding" in `AGENTS.md`). `desktopIcon` (.ico) is the icon of
  the window and of the installer; `desktopPackageName` names the installer package.
- Window size: `desktop.window.size` and `desktop.window.minSize` in `gradle.properties`.

The window opens where it was closed. When that place is on a screen that is no longer connected, or its title bar
cannot be reached, it opens centred on the primary screen (`openingBounds`, tested by `:desktopApp:jvmTest`).

The app is open only once per application id and user account. A second start brings the open window to the front, also a
minimised one, hands over its link if it has one, and ends. Two processes would share one session, and the server ends a
session whose refresh token is used twice. `SingleWindow` decides with the lock of the file `.<applicationId>.lock` beside
the data folder; the system releases it when the process ends, so a crash blocks nothing.

- The window gets up to 10 seconds to answer. If it does not, because it hangs or cannot be reached (Windows before 10
  version 1803, or a data folder whose path is too long for a socket file), the second start shows a message that the app is
  already open, and ends with exit code 1. It never opens a second window.
- A start that meets a window that is just closing waits for its end and opens a new one.
- Only where files cannot be locked at all, such as on some network drives, the app starts without this protection.
- Products with different ids run side by side. To open the app twice while developing, give the second one an id of its
  own: `./gradlew :desktopApp:run -Papp.id=com.example.second`.
- Windows may bring the window up without giving it the keyboard.

`SingleWindowTest` starts real processes; the window itself has no automatic test.

Escape goes back from a sub page, like its back button (`EscapeKeyTest`, which needs a display).

## Links

What a link opens is in `navigation/README.md`, "Links". Windows starts the app with the link as its first argument. When a
window is open already, the new process gives the link to it and ends (`LinkHandover`, a socket file in the data
folder); otherwise the app starts with the link. `https` links stay in the browser on a desktop system.

The installer does **not** register the scheme. Until a product adds that to its installer, register it for the
current user, here for `exampleapp`:

```bat
reg add HKCU\Software\Classes\exampleapp /v "URL Protocol" /d "" /f
reg add HKCU\Software\Classes\exampleapp\shell\open\command /ve /d "\"C:\path\to\App.exe\" \"%1\"" /f
```

From Gradle: `gradlew.bat :desktopApp:run -PlinkScheme=exampleapp --args="exampleapp://account"`.

## Data on the computer

Desktop systems do not separate the data of two apps, so the token folder (`%APPDATA%\<applicationId>`) and the
preferences node are named after the application id. Two products on one computer keep separate sessions; never
change the id of a released product.

<!-- setup:if template -->
Versions before this rule wrote to fixed names (`StructuredBarebone`, `org/structured_barebone/app`) that every
product shared. That data does not say whose it is, so by default only the template under its own id adopts it. An
app with another id, from a brand file or from `app.id`, does not. A product that was already installed at its users
sets the brand key `adoptLegacyDesktopData=true`; do that for one product only, because on a computer with two of
them the first one started gets the session. Without the key its users sign in once more. The data is moved on the
first start under the new id, never copied and never looked for again.
A product made with `tools/setup` has no such installations, so none of this is in it.
<!-- setup:end -->

## Release build (MSI)

Windows is the only packaged desktop target. On macOS and Linux the app is meant for development only (from
Gradle, not exercised), and its token file is not encrypted (`data/README.md`).

`gradlew.bat :desktopApp:packageReleaseMsi` builds a per-user installer (no install directory page, Start
menu and desktop shortcuts). It needs WiX 3 on the machine (present on GitHub's Windows runners) and
refuses to run without `desktop.upgradeUuid` in `gradle.properties` or, for a brand with an `applicationId` of its own, the brand key `upgradeUuid`: Windows tells releases of one product apart by that
code, so generate one UUID per product and never change it. `vendor` (publisher) and `desktopIcon` are
optional brand keys. ProGuard stays off in the release build because it removed the Ktor
service providers. The MSI is not code-signed; Windows SmartScreen warns about unsigned installers.
The whole flow is in `docs/release.md`.
