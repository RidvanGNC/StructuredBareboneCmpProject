# CI tooling (`:tools:ci`)

Developer tooling written in Kotlin; nothing here ships to users and no app module depends on it.

## `local`: run CI on this machine

Runs `.github/workflows/ci.yml` with [act](https://github.com/nektos/act) in Docker instead of GitHub Actions, and can
write the result as a GitHub commit status.
<!-- setup:if maintenance -->
The weekly maintenance uses it as its test gate.
<!-- setup:end -->

```bash
./gradlew -q :tools:ci:run --args="local"                          # HEAD (committed state only)
./gradlew -q :tools:ci:run --args="local --pr 19 --status ci-gate"  # a pull request, result written as ci-gate
./gradlew -q :tools:ci:run --args="local --job kmp"                # one job only (no --status)
```

Needs Docker, act (0.2.89 or later) and git; `--pr` and `--status` also need a signed-in `gh`.
Exit codes: 0 green · 1 red · 2 usage or setup error (nothing was tested). Gradle prints "BUILD FAILED" after a red run;
that only repeats the exit code.

How it works:

1. The commit (HEAD, `--ref` or the PR head) is checked out fresh under `build/ci-local/<sha8>/src` with line endings
   exactly as stored, so `gradlew` keeps LF on Windows. Uncommitted changes are never part of a run.
2. The runner image for `ubuntu-latest` is built locally from `runner/Dockerfile`: act's `catthehacker/ubuntu:act-24.04`
   pinned by digest, plus the native libraries GitHub's runner already has and the Compose UI tests load through
   Skiko (libGL, libEGL, X extensions). The tag follows the Dockerfile content, so a change builds a new image.
3. The Android SDK is a Docker volume (`cmp-ci-android-sdk`, mounted at `/opt/android-sdk`). On the first run the
   licenses accepted on this machine (`$ANDROID_HOME/licenses`) are copied into it; the Android Gradle plugin then
   downloads the Linux packages it needs into the volume. The Gradle home is the `cmp-ci-gradle` volume, so later runs
   reuse downloads.
4. Every selected job for `ubuntu-latest` runs with `act push`. The `ios` job needs a Mac: it is not run, and the summary and
   the commit status say so. A job is green only when act exits 0 and its log says "Job succeeded"
   without "Job failed". Logs and `summary.txt` stay in `build/ci-local/<sha8>/`.
<!-- setup:if template -->
   The `variants` job, which tests products made by `tools/setup`, is left out in the same way: it repeats the tests on the
   same dependencies. Run it with `--job variants` after a change to `tools/setup`.
<!-- setup:end -->
5. With `--status <context>` the tool writes `pending` at the start and `success`/`failure` at the end
   (`gh api repos/{owner}/{repo}/statuses/<sha>`; no Actions minutes). Interrupting the run writes `error`.

Differences from GitHub:

- The `ios` job never runs here; only GitHub (or a Mac) tests iOS.
- A pull request is tested at its head commit (GitHub tests the merge with `main`).
- act copies the checkout into the job container, and on Windows that copy has no executable bits. In the test
  checkout only, the tool adds one step after each `actions/checkout` step that runs `chmod +x` on the files git
  records as executable (mode 100755, listed on the host because act does not copy `.git`), as `actions/checkout`
  does on GitHub. No other step changes.
- act runs without its cache server (`--no-cache-server`): the job container cannot reach it through the Windows
  firewall and `setup-gradle` would wait about ten minutes for its cache save to time out. The cache steps of
  `setup-gradle` skip; the `cmp-ci-gradle` volume keeps Gradle's downloads instead.

Jobs run on a user-defined Docker network (`cmp-ci`, created on first use): with act's default host network the
Gradle client cannot reach its own daemon on Docker Desktop.

To reset the caches: `docker volume rm cmp-ci-android-sdk cmp-ci-gradle`.

<!-- setup:if maintenance -->
## `maintenance`: weekly dependency and security updates

Runs on the maintainer's Windows computer. Result: one local commit with every update that fits the policy, tested by the
`ci.yml` jobs that run on Linux. You read the report and send it. There are no update pull requests.

```powershell
scripts\maintenance.cmd scan       # update candidates and known vulnerabilities; changes nothing
scripts\maintenance.cmd run        # the maintenance; needs Docker, act and a signed-in Claude Code
scripts\maintenance.cmd send       # push the tested commit to main (you only)
```

Exit codes: 0 ready or up to date · 1 red, cannot be sent · 2 could not run. The script starts the installed tool directly,
because `gradlew run` turns every exit code into 1. Elsewhere: `./gradlew :tools:ci:installDist` and then
`tools/ci/build/install/ci/bin/ci maintenance ...`.

### What a run does

1. Opens a temporary git worktree of `origin/main`. Your folder and uncommitted work are not touched.
2. Resolves every Gradle configuration of the root build (`gradle/resolved-modules.init.gradle.kts`, no build file changes);
   asks [osv.dev](https://osv.dev) for known vulnerabilities. Only public package names and versions are sent.
3. Compares the version catalog, the Gradle wrapper and the pinned GitHub Actions with their registries
   and writes the updates the policy allows. Refreshes the wrapper files.
   Nothing to do: the run ends here as "up to date".
4. Commits on `maintenance/<date>` and runs the `ci.yml` jobs with `local` (not `ios`).
5. Claude is called only when this does not work out by itself: the build no longer resolves, CI is red, or a vulnerability with
   a known fix remains in shipped dependencies. It gets at most two rounds, a narrow tool list and the
   `cmp-maintenance` skill, and may change the version catalog only; any other change makes the run red.
6. Writes `build/maintenance/<date>/report.md` with the logs next to it, and the state file. It never pushes.

`send` pushes only the tested commit and never forces. When `main` has moved, the commit goes on top of it, every CI job runs
again and you are asked before the push.

### Update policy

In `UpdatePolicy.kt`, covered by tests.

| Case | Result |
|---|---|
| Highest stable version of the same major, published at least 7 days ago | applied |
| Newer, but younger than 7 days or without a known date | waits |
| The installed version has a known vulnerability | the fix is applied without waiting |
| Built with a newer version of another catalog entry than the run leaves there | waits for that entry; both are applied in one run |
| New major, changed license, or a fix that exists only in a new major | "decision needed" in the report |
| Pre-release or a version with a known vulnerability | never proposed |
| A registry that cannot be read | exit 2, never "up to date" |

Modules that share a catalog version move only to a version all of them have. What a release was built with comes from its
published POM file: Gradle takes the higher version, so without this rule one update could bring another one along, for
example Coil a new Compose version. Any `org.jetbrains.kotlin` artifact in that file, usually `kotlin-stdlib`, counts as the catalog
entry `kotlin`; a library whose POM names none, such as `kotlinx-serialization-json`, is not held back. A security fix does not wait for that. Vulnerabilities in transitive build tooling are
listed in the report but do not make a run red; those in shipped dependencies do when nothing can be sent. Not covered: `compileSdk`/`minSdk`/`targetSdk`, the Java
version in the workflows, and the runner image in `runner/Dockerfile`.

### Reminder

One reminder serves all maintained repositories on the computer. It is not part of this repository: it comes from the backend
base repository (`tools/bakim-hatirlatici.ps1 -Kur`) and asks at sign-in when the last successful maintenance is
older than the interval. Add this repository to its list with:

```powershell
scripts\maintenance.cmd register            # every 7 days; --days <n> changes it
```

The contract, shared with that script (names must not change on one side only): `~/.bakim/projeler.json` lists the projects
(`ad`, `klasor`, `komut`, `gun`); `~/.bakim/cmp-base.json` holds the last run (`sonKosu`, `sonBasarili`, `sonuc` =
`hazir`/`guncel`/`kirmizi`/`hata`, `commit`, `dal`, `rapor`, `gonderildi`). A red or failed run does not move `sonBasarili`.
The `BAKIM_DIZIN` environment variable moves the folder for a trial.
<!-- setup:end -->

## Removing it

<!-- setup:if maintenance -->
- Weekly maintenance only: delete `scripts/maintenance.cmd`, `.claude/skills/cmp-maintenance/`, the "Weekly maintenance" section
  of `AGENTS.md` and, in this module, `gradle/`, the `maintenance` lines in `Main.kt`, the sources `ClaudeResult`, `DependencyFiles`, `Http`,
  `Maintenance`, `MaintenanceRecord`, `MaintenanceReport`, `Osv`, `ResolvedModules`, `UpdatePolicy`, `UpdateScanner` and `Version`, and the
  tests `DependencyFilesTest`, `MaintenanceFilesTest` and `UpdatePolicyTest`.
<!-- setup:end -->
- The whole module: also delete `tools/ci/` and the `include(":tools:ci")` line in `settings.gradle.kts`. When `tools/setup` goes
  too, the `kotlinJvm` plugin line in `gradle/libs.versions.toml` and its `apply false` line in the root `build.gradle.kts`.
