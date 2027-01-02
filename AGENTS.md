# AI contributor instructions

<!-- setup:if template -->
This is a template, not a product with fixed business choices.
<!-- setup:end -->
Before an AI changes architecture, authentication, tenancy, package delivery, persistence, routing, or a public API, it must inspect
the relevant decision guide and ask the user only the unresolved questions below. Do not infer a
high-impact answer from demo fixtures.

## Required decision gates

<!-- setup:if tenant -->
### Tenant or authorization work

Ask:

1. Is this deployment single-tenant, multi-tenant, or optionally tenant-aware?
2. What backend-owned identity, membership, role, and isolation model is authoritative?
3. Which clients need tenant selection, and which packages are entitlement-controlled?

Then read `docs/tenant-architecture.md`, `packages/tenant/README.md`, and
`contracts/tenant-api.openapi.yaml`. Treat every client-provided tenant ID as a selector, never as
authorization proof.
<!-- setup:end -->

### New feature package work

Ask:

1. Is the package installed for every release, entitlement-controlled, or experimental?
2. Which clients need it: this one, the separate web base, or both?
3. What API contract, roles, audit events, and removal/migration path are required?

Register only compiled local code. Do not introduce remote code loading.

### Web work

This repository has no web client and no web target. The web client is the separate React base
(`BaseReactFrontendProject`); do that work there and share only the API contract.

### KMP work

Ask which targets are required and whether the feature needs native UI or shared Compose UI. Keep
platform-specific implementations behind source-set boundaries and verify every locally available
target. iOS sources can be type-checked without a Mac:
`gradlew compileTestKotlinIosSimulatorArm64`; linking and running them needs one (the `ios` CI job).

## Working rules

- Prefer API contracts over implementation code shared with the web base.
- Keep optional packages out of base-app dependencies until the host opts in.
- Keep demo data visibly labelled as fixture data.
- Update the nearest README/decision guide when a new choice or integration point is introduced.
- Never add secrets to client code, fixtures, or documentation.
- Write all identifiers (variables, functions, classes, files) in English.
- Use stable releases only (no alpha, beta or RC); verify new dependency sets by building and running every target available locally.
<!-- setup:if android -->
- Android application code lives in `:androidApp`.
<!-- setup:end -->
- Kotlin Multiplatform modules apply `id("kmp-library")` (`build-logic`), which holds the targets, the Java and Android SDK levels and the Android host tests for all of them. A module build file adds only its namespace and dependencies.
- Tests of a new module run in CI without a change to `ci.yml`: test tasks are named there without a module (`BuildRulesTest`).
<!-- setup:if template -->
- GitHub Actions is switched off in this repository; its workflows are a template for products. Every job but `ios` runs locally (`tools/ci/README.md`), and the readmes say that iOS is not tested.
<!-- setup:end -->
- Run the tasks listed in `.github/workflows/ci.yml` before committing; the rule tests in `composeApp` check route, ViewModel and repository registration.
- A feature is installed in one place, `installedFeatures` in `composeApp` (plus its Gradle dependency; `scripts/setup.* module add` writes both); hosts call `startApp`, never `initKoin` (`ModuleRulesTest`). See `navigation/README.md`.
- Never hard-code user-visible text: use Compose Resources; see the localization section of `docs/architecture-decisions.md` to add a language.
- Sizes, colors and type styles come from `:theme` tokens only; raw `dp`/`sp`, `Color(0x...)`, `fontSize`, `FontWeight` and `RoundedCornerShape` are allowed in `:theme` alone (`StyleRulesTest`, no exception list).
- Feature modules are compiled-in `FeatureModule`s in the `:feature` registry; entitlement filtering belongs to `:packages:tenant`, never to the base. The base defines no permission keys of its own; it only evaluates the ones a feature declares (`UserPermissions`, `hasPermissions`), and the server decides.

## Branding (removable)

`gradle/brand.gradle.kts` lets one build produce differently named apps: `-PbrandFile=<properties file>` (see `gradle/brand.properties.example`) or `-Pbrand.<key>=<value>` sets `productName`, `applicationId`, `desktopPackageName`, `upgradeUuid` (for the MSI; a brand with its own `applicationId` cannot use `desktop.upgradeUuid`), `vendor`, `androidIconDir`, `desktopIcon` and the links `linkHost`, `linkScheme` and `linkPaths`. A product with a single fixed identity does not need it. To remove it, delete `gradle/brand.gradle.kts` and `gradle/brand.properties.example`; the builds then use `app.name` and `app.id` from `gradle.properties`, and the line that applies `gradle/brand.gradle.kts` in the root `build.gradle.kts` can go as well; keep `extra["brandValues"] = emptyMap...` above it, which the builds read. Do not read brand values anywhere else.

## Setup tool (removable)

`scripts/setup.cmd` (Windows) and `scripts/setup.sh` add and remove modules; see `tools/setup/README.md`.

<!-- setup:if template -->
- `new` makes a product in a new folder. Never rename this repository in place, and ask the user the questions of the tool
  instead of choosing the name, id or modules yourself. Then pass the answers as options with `--yes`; the menu is for people.
- Whatever a product may not have is marked with `setup:if <condition>` … `setup:end` or listed in `ProductFiles.kt`. A change that
  adds a platform host, a test about one, or a link to an optional module needs such a mark; `NewProductTest` shows where.
<!-- setup:end -->
- Install, remove or create a module with `module add|remove <name>` and `feature new <name>`, not by hand in three files.
- To remove the tool, delete `tools/setup`, `scripts/setup.*` and the `include(":tools:setup")` line in `settings.gradle.kts`.

<!-- setup:if maintenance -->
## Weekly maintenance (removable)

Dependency and vulnerability updates are prepared once a week on the maintainer's computer as **one tested commit**; there are no update pull requests, no Dependabot and no Renovate. `scripts/maintenance.cmd run` works in a temporary worktree of `origin/main`, runs every `ci.yml` job locally and never pushes. The rules, the update policy and the reminder are in `tools/ci/README.md`.

- `scripts/maintenance.cmd send` pushes to `main`: **only the user runs it**, never an agent.
- The policy lives in `UpdatePolicy.kt` (tested). Do not loosen it, a test or a rule to turn a red run green; the breaking update is reverted and reported.
- It checks this repository, never a customer installation.
- To remove it, follow the last section of `tools/ci/README.md`. A product that prefers pull requests on GitHub adds a `.github/dependabot.yml` for `gradle` and `github-actions` instead.
<!-- setup:end -->

## Sign-in (removable)

Email and password sign-in is part of the template (`:screen:login`, the session gate in `composeApp/App.kt`, the identity endpoints in `contracts/backend/v1.json`). `AppConfig.accountMode` (build setting `accountMode`) switches it: by default it is required with a backend and off without one. Without a backend it uses `SampleAccounts`, in debug builds only; never put a real password there and never let a release build set `debugBuild`. Another sign-in method replaces `SessionMethod`, `UserRepository` and `SignInContent` from its own package (`data/README.md`).
<!-- setup:if account -->
Registration, password reset and change, the list of sessions and account deletion are the optional `:packages:account`, which the base does not install (`packages/account/README.md`).
<!-- setup:end -->
<!-- setup:if device -->
Sign-in with a device key and pairing codes, for a backend made with `--auth devices`, is the optional `:packages:device`, not installed either (`packages/device/README.md`). It excludes `:packages:account`.
<!-- setup:end -->
Ask the decision-gate questions before changing the authentication method; social sign-in and two-factor are not part of the template.
