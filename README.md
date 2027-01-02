<p align="center">
  <img src="docs/images/logo.svg" alt="CMP logo" width="336">
</p>

<h1 align="center">Structured Barebone CMP</h1>

<p align="center">A starting point for Android, iOS and Windows apps in Kotlin Multiplatform and Compose.</p>

<p align="center"><a href="#quick-setup">Quick setup</a> · <a href="#running-it">Running it</a> · <a href="#what-is-ready">What is ready</a> · <a href="#development">Development</a> · <a href="#documents">Documents</a></p>

<p align="center"><b>English</b> · <a href="docs/readme/tr.md">Türkçe</a> · <a href="docs/readme/ru.md">Русский</a> · <a href="docs/readme/zh.md">中文</a></p>

One code base for three platforms, with sign-in, navigation, themes, languages and tests already in place. Keep it small, or add
accounts, images or several organizations as modules.

There is no web client here. The separate React base (`BaseReactFrontendProject`) shares the API contract with this template, not code.

## Quick setup

You need [git](https://git-scm.com/downloads) and [JDK 17 or newer](https://adoptium.net/); to build the app also the
[Android SDK](https://developer.android.com/studio).

```bash
git clone https://github.com/RidvanGNC/StructuredBareboneCmpProject.git
cd StructuredBareboneCmpProject
```

Then open the menu. The first start takes a minute or two.

<table align="center">
  <tr><th align="left">System</th><th align="left">How to open the menu</th></tr>
  <tr><td>Windows</td><td>Double-click <code>scripts\setup.cmd</code>, or in a terminal: <code>.\scripts\setup.cmd</code></td></tr>
  <tr><td>macOS, Linux</td><td><code>scripts/setup.sh</code></td></tr>
</table>

<kbd>↑</kbd> <kbd>↓</kbd> choose, <kbd>Space</kbd> selects, <kbd>Enter</kbd> goes on and <kbd>Esc</kbd> goes back. Not sure? Press <kbd>Enter</kbd>: the
recommended answer is already selected.

<p align="center">
  <img src="docs/images/setup-menu.png" alt="The setup menu in a terminal: answered questions, and the choice of optional modules" width="720">
</p>

The menu writes your app into a new folder, with its own name, id and git repository. Nothing in this folder changes, and no name of
the template is left in the new one.

<details>
<summary>Without the menu: one command</summary>

```bash
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

`--yes` asks nothing; what you leave out gets its default. On Windows write `scripts\setup.cmd`.

| Option | Meaning |
| --- | --- |
| `--platforms android,desktop,ios` | which apps; all by default |
| `--backend https://api.example.com` | address of the backend; none by default |
| `--accounts auto\|none\|optional\|required` | sign-in; by default required with a backend and off without one |
| `--language system\|en\|tr` | first language; by default that of the device |
| `--packages account,images,tenant` | optional modules; none by default |
| `--no-sample`, `--no-maintenance`, `--no-git` | leave out the sample pages, the weekly updates or the git repository |
| `--dry-run` | show what would happen and write nothing |
| `--plain` | ask line by line, without the menu (also good for a screen reader) |

All options: [setup tool](tools/setup/README.md).

</details>

## Running it

These work in this folder and in the app you made. In PowerShell write `.\gradlew` for `./gradlew`.

```bash
./gradlew :desktopApp:run              # desktop window
./gradlew :androidApp:installDebug     # Android device or emulator
./gradlew generateIosConfig            # iOS, on a Mac; then open iosApp/iosApp.xcodeproj
```

Without a backend address the app shows sample data. Nothing in it signs in a real user or grants access.

| Platform | Package | State |
| --- | --- | --- |
| Android | APK, AAB | built and tested |
| Windows | MSI | built and tested; nobody has run the installer itself yet |
| iOS | none yet | the shared code compiles; **the app is not tested here**, see below |
| macOS, Linux | none | for development only; sign-in tokens are stored there **without encryption** |

> [!IMPORTANT]
> **iOS is not tested in this repository.** Before you rely on it, build the app and run its tests in your own environment: on a Mac with
> Xcode, or in your own GitHub repository, where the `ios` job of [ci.yml](.github/workflows/ci.yml) does both.

## What is ready

- **App shell.** Navigation that fits phones and wide windows, light and dark theme, English and Turkish texts.
- **Sign-in.** Email and password, renewed sessions, and tokens encrypted by Android, Windows or iOS.
- **Backend.** A client made for an OpenAPI contract, with retries, clear errors and a check for outdated versions.
- **Rules that are tested.** Forgotten registrations, raw colors and hard-coded texts fail a test, not a review.
- **Releases.** A workflow builds the Android files, signed once you add your key, and the unsigned Windows installer as a draft release.
  It is a template for your own repository and has not run here.
- **Updates.** On Windows `scripts\maintenance.cmd run` prepares one tested commit with new library versions and never pushes. You start it,
  for example once a week; it needs Docker, act and Claude Code.

Optional modules, in the app only when you choose them:

| Module | What it adds |
| --- | --- |
| [`account`](packages/account/README.md) | registration, password reset and change, sessions, account deletion |
| [`device`](packages/device/README.md) | sign-in with the key of a paired device; replaces `account` |
| [`images`](packages/images/README.md) | pictures from a server, with a cache |
| [`tenant`](packages/tenant/README.md) | several organizations, each with its own features |
| [`sample`](packages/sample/README.md) | sample pages; the only module that is installed from the start |

## Development

```bash
./gradlew jvmTest test                                    # tests
./gradlew -q :tools:ci:run --args="local"                 # the main CI job on this computer; needs Docker and act
```

Before a commit, run the tasks in [ci.yml](.github/workflows/ci.yml). A new page with its texts and tests:
`scripts/setup.sh feature new <name>`.

## Documents

| Topic | Document |
| --- | --- |
| Decisions and their reasons | [docs/architecture-decisions.md](docs/architecture-decisions.md) |
| Pages, menu, permissions, links | [navigation/README.md](navigation/README.md) |
| Backend client, sessions, secure storage | [data/README.md](data/README.md) |
| Colors, sizes, your own brand | [theme/README.md](theme/README.md) |
| Several organizations | [docs/tenant-architecture.md](docs/tenant-architecture.md) |
| API contracts | [contracts/README.md](contracts/README.md) |
| Release files and signing | [docs/release.md](docs/release.md) |
| Version numbers | [VERSIONING.md](VERSIONING.md) |
| Setup tool and modules | [tools/setup/README.md](tools/setup/README.md) |
| Local CI and weekly updates | [tools/ci/README.md](tools/ci/README.md) |
| Rules for AI contributors | [AGENTS.md](AGENTS.md) |

## License

[MIT](LICENSE): free for personal and commercial use; you may change and sell what you make. A copy of this repository keeps the
copyright line. A product made with the setup tool does not have to carry it, and you choose its license.
