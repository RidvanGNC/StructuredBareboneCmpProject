# Samples

`:packages:sample` holds every sample of the template in one feature, and nothing else depends on it. It is installed by
default so that a new project has something to look at; a product removes it.

| Sample | Shows |
| --- | --- |
| `SampleFeature.kt` | what a feature brings: pages, a menu entry, the start page, a section on the home page, a Koin module |
| `WorkspaceScreen` ("Operations Workspace") | a page with loading and error state, cards, grouped lists and a language choice |
| `SampleRecordList` | a list screen: search, filter, sort order, a list on phones and a grid on wider windows |
| `SampleRecordScreen` | a sub page with a parameter, a link (`/samples/{id}`) and a way back to the same place in the list |
| `WorkspaceViewModel`, `SampleRepository` | a `PagedList` over a repository, and a list that a guest sees in part |
| `SampleAppTest` | testing a feature in the real app shell |

Everything it shows is fixture data: 1,000 generated records from memory and fixed numbers. Its labels, such as
"Multi-tenant demo" and "packages enabled", do not activate anything; for tenants see `:packages:tenant`.

Without a backend, in debug builds with optional accounts, a guest sees the newest 40 records. The package registers that
as a `GuestContent` with the key `sample.records` (see "Guests" in `data/README.md`). A backend would open the same key itself.

## Copying a sample

Copy the list for a real one and replace the repository call. Decide first the backend contract, the permissions, what
guests see, and the loading, error and empty states. A new feature is a module of its own, built like this one; see "Adding a
feature" in `navigation/README.md`.

A product can name its own start page while the samples are still there; then the samples must give theirs up:
`sampleFeature.copy(startPage = null)`. Two start pages are refused when the app starts.

## Removing it

1. `include(":packages:sample")` in `settings.gradle.kts`.
2. `implementation(project(":packages:sample"))` in `composeApp/build.gradle.kts`.
3. `sampleFeature` in `features` of `composeApp/.../InstalledFeatures.kt`, and its import.
4. This directory.

The app then opens on the home page of the base, which shows what the installed features put there, or a short note while
there is nothing. All tests pass without the samples; `ModuleRulesTest` fails when any other module or test refers to them. What
remains are mentions in the documentation: the "Demo" section of `docs/readme/` and what
`git grep packages/sample -- "*.md"` finds.
