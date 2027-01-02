# Setup tool (`:tools:setup`)

Developer tooling written in Kotlin; nothing here ships to users. `scripts/setup.cmd` (Windows) and `scripts/setup.sh` (Linux,
macOS) start it from any folder. It needs JDK 17 or newer and git, and no Android SDK: the scripts build this folder alone, as a small
Gradle build of its own. The first start takes a minute or two.

Every command checks everything first and writes afterwards. `--dry-run` prints the changes and writes nothing. Exit codes: 0 done ·
2 refused, nothing was changed.

<!-- setup:if template -->
## A new product

```bash
scripts/setup.sh                           # the menu; `new` is the same
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

In a terminal a menu asks what the options do not say: ↑ ↓ choose, Space selects one of several, Enter goes on, Esc goes back and
Ctrl+C leaves without writing. The suggestions follow the answers before them, and the last page shows everything before it is written.
Where there is no terminal (a script, the CI), or with `TERM=dumb`, `new` asks the same questions line by line and Enter takes the
value in brackets; without the word `new` the script then only prints its help. `new --plain` asks line by line everywhere. `NO_COLOR` switches colors and the logo off. The questions are in `ProductQuestions.kt`, the menu in `Menu.kt` and the
terminal in `Screen.kt`; it reads single keys with [JLine](https://github.com/jline/jline3), the only library of the tool.

| Option | Default | |
| --- | --- | --- |
| folder | beside this repository, named after the product | must be new or empty, and outside this repository |
| `--name` | from the folder, or `My App` | shown to people; also gives the name in the code (`FieldNotes`) |
| `--id` | `com.example.` and the name | application id on every platform **and** base package of the code. It never changes after the first release |
| `--platforms` | `all` | `android`, `desktop`, `ios`, separated by commas |
| `--backend` | `none` | root address, `https`; `http` for this computer only |
| `--accounts` | `auto` | `auto`, `none`, `optional`, `required`; see "Data source and accounts" in `docs/architecture-decisions.md` |
| `--language` | `system` | the language until the user picks one: `system`, `en`, `tr` |
| `--packages` | `none` | modules under `packages/`. `all` is every one that fits into one app with the others: without `device`, which excludes `account`. One that is not chosen is not in the product |
| `--sample`, `--no-sample` | with it, when there is a `packages/sample` | the sample pages |
| `--maintenance`, `--no-maintenance` | with it | the weekly maintenance of `tools/ci` |
| `--no-git` | | no git repository in the new folder |
| `--plain` | | line by line instead of the menu |
| `--yes` | | asks nothing |

The product is made from the files git tracks here, as they are in your folder now: no build output, no local files, no history.
Backend, accounts, language, name, id and a new Windows upgrade code go to `gradle.properties`, where they can be changed later (not the id
and the upgrade code of a released product). The tool never asks for a secret; signing keys belong in the secrets of the repository
(`docs/release.md`). A git repository is started and everything staged, with `gradlew` recorded as executable; the first commit
is yours.

**Without a platform** means without its app: `androidApp`, `desktopApp` or `iosApp`, its CI and release jobs and its tests are left out. The
shared modules keep all their targets, because they cost nothing until they are built and the app can be added later. A full
build of a product without Android therefore still needs the Android SDK.

### What a product does not get

- The name of this template, in any spelling, in file contents, paths, Gradle, Xcode, resources and tools. `TemplateNames.kt` has the
  spellings; when one is left, the tool stops and names the place.
- The code that takes over data of old desktop installations. A product has none, and must not touch what another app left.
- `LICENSE` (a product chooses its own), `docs/readme`, `docs/images`, `README.md` (it gets one of its own) and the `new` command with its menu and its library.

Lines that only some products get stand between two comment lines of their own, in Kotlin, YAML, TOML, properties and Markdown:

```kotlin
// setup:if desktop
include(":desktopApp")
// setup:end
```

The condition is `template` (never in a product), `android`, `desktop`, `ios`, `maintenance` or the name of a module under `packages/`. They
may be nested. The template builds with all of them. Whole files are listed in `ProductFiles.kt`. Mark whatever names a platform app
or links to an optional module: `NewProductTest` makes products in memory, with every choice of platforms, and names what was
forgotten. The `variants` job in `ci.yml` builds and tests three of them.

<!-- setup:end -->
## Modules

```bash
scripts/setup.sh module list
scripts/setup.sh module add account
scripts/setup.sh module remove account            # out of the app; the folder stays and is still built and tested
scripts/setup.sh module remove account --delete   # the module as well, with the tests of the app that are about it
```

A module lives in `packages/<name>` and offers one public `val` or `fun` called `<name>Feature` (`fieldNotesFeature` for `field-notes`).
Three places know it, and the tool edits them line by line:

| Place | |
| --- | --- |
| `settings.gradle.kts` | `include(":packages:account")`: the module is part of the build |
| `composeApp/build.gradle.kts` | the dependency in `commonMain`: the app may use it |
| `composeApp/.../InstalledFeatures.kt` | the feature in `features`, with its import: the app shows it |

- Adding twice changes nothing, and removing brings the files back to what they were before adding. Settings you wrote into the entry
  yourself, such as `accountFeature(AccountOptions(deletion = true))`, go with it.
- Two modules that replace the same part of the app are not installed together. One of them says so in its `<name>Feature`, with
  `excludes = setOf("account")` in its `FeatureModule`; `add` then names the module to take out first, and an app with both does not start.
- When a place does not look as expected, nothing is changed and the message names the file, the line and what to write by hand.
- `remove` refuses while other code of the app uses the module. `--delete` also refuses while another module depends on it or git
  has not recorded its files, and it lists the documents that still mention it.

## A new feature module

```bash
scripts/setup.sh feature new field-notes
```

Creates `packages/field-notes` with a page and its menu entry, a view model, texts in English and Turkish, a Koin module and tests, and
installs it. It passes the rule tests as it is. `base` cannot be its name, because the app has a `baseFeature` of its own. Pages, permissions and guests: `navigation/README.md`.

## Tests

`./gradlew :tools:setup:test`, or `./gradlew -p tools/setup test` without the rest of the build.
