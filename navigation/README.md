# CMP navigation

Pages, menu and the way between them for the open app, signed in or as a guest. The web base has its own routing.

`SetupNavGraph` draws a bottom bar on phones and a side rail on wider windows (`LayoutSize` from `:theme`) around the
pages of `AppFeatures`. The module knows no screen: the pages of the template are declared in
`composeApp/.../BaseFeature.kt` in the same way as those of a feature. The sign-in screen is not a page of a feature: the
app shell shows it while signed out (see `composeApp`), and a guest opens it over a page (see "Guests").

## Adding a feature

A feature module depends on `:navigation` (which brings `:feature`) and offers one `AppFeature` value. The user
interface part lives here and not in `:feature`, so that `:di`, which needs only the identity and the hooks of a
feature, stays free of Compose.

```kotlin
@Serializable data object NotesPage
@Serializable data class NotePage(val id: String)

val notesFeature = AppFeature(
    module = FeatureModule("notes", "1.0.0", featureIds = listOf("list"), koinModules = listOf(notesModule)),
    pages = listOf(
        page<NotesPage>(featureId = "list") { _, navigator -> NoteList(onOpen = { navigator.open(NotePage(it)) }) },
        page<NotePage>(parent = NotesPage::class, permissions = setOf("notes.view")) { route, navigator ->
            NoteScreen(route.id, onBack = navigator::back)
        },
    ),
    menu = listOf(MenuEntry(NotesPage, Res.string.notes, Res.drawable.ic_notes, order = 150, featureId = "list")),
    startPage = NotesPage,
    slots = listOf(SlotContent(AppSlot.PROFILE) { navigator -> NoteSettings() }),
)
```

Then add the Gradle dependency to `composeApp/build.gradle.kts` and the value to `installedFeatures`
(`composeApp/.../InstalledFeatures.kt`). That is all for Android, desktop and iOS: `startApp` registers the Koin
modules and hooks, `App()` shows the pages of the same value.

- **Page**: a route type and its content. The properties of the route are the parameters of the page. A page is not in
  the menu by itself. A sub page names the route of its menu entry as `parent`; that entry stays selected.
- **Menu entry**: opens a page. Smaller `order` first; the base uses 100 (home) and 200 (profile), the default is 1000.
- **Start page**: replaces the one of the base; one feature may name one. While the user may not see it, the app starts
  on the first menu entry. When that changes, the app goes to the new start page.
- **Slots** (`AppSlot`): `TOP_BAR` beside the actions of every `ScreenHeader`, `HOME` and `PROFILE` as sections. A
  product page that replaces one of these shows them with `FeatureSlot(AppSlot.HOME, navigator)`.
- **`AppNavigator`**: `open(route)`, `back()`, and `openTopLevel(route)`, which does the same as a click in the menu. Pass
  callbacks to the screens instead of the navigator, so they can be shown and tested alone.

`AppFeatures` refuses half a registration when the app starts and in the tests: a menu entry or start page without a
page, an unknown parent, two pages with one route, a feature id its module does not declare.

## Who sees what

Pages, menu entries and slots may name a `featureId` and `permissions`. `FeatureAccess` (`:feature`) asks the
`FeatureVisibilityPolicy` and the `UserPermissions`; both have to agree. A part without a feature id goes with its
module. The menu follows the changes both report. A menu entry is also hidden while its page is. A page the user may not
see is not composed: whoever navigates to its route gets a "not available" page with a way back.

This shapes the interface only. The backend must still authorize every protected operation.

### Guests

With guest access (see `docs/architecture-decisions.md`) a part also names the content it belongs to:

```kotlin
page<NotesPage>(permissions = setOf("notes.view"), guestContent = "notes.list") { … }
page<AboutPage>(guestContent = FeatureAccess.OPEN_TO_GUESTS) { … }   // shows nothing the server protects
SlotContent(AppSlot.HOME, guestContent = "notes.list") { … }
```

- A guest sees a part while the server has its content open. **Without `guestContent` a part is closed for guests**, so a
  forgotten key hides a page and never shows one. A menu entry without a key goes with its page.
- A guest who gets to a closed page sees "Sign in to continue" with a button; after signing in the page opens.
- `navigator.signIn()` opens the sign-in over the current page. Cancel, back and Escape return to it, and the next form
  starts empty. After signing in the page is still open. `navigator.signIn(continueAt = NotePage("7"))` opens that page
  on top; for a signed-in user it opens it at once. A second call replaces an open sign-in. Both survive a restarted process.
- `SignInButton()` does the same from anywhere on a page and is not there for a signed-in user.
- A list that a guest sees in part passes `onSignIn` to `PagedLazyList` or `PagedLazyGrid` (`:ui`). How a view model
  learns the limit and loads again is in `data/README.md`, "Guests".

## A choice before the pages

A feature that needs a decision of the user first registers an `AppGate` in Koin. It stands in place of the pages until
the `scope` it wants, which names the data they belong to, is also the `opened` one. When the scope is lost or another one
follows, the shell drops the back stack, the view models and the saved state, as for another user. The first scope of a
session drops nothing, so a guest who signs in finds the page again; a `SessionGate` (`:data`) keeps that page from
loading before the choice. Only one gate is possible. `:packages:tenant` is the example.

## Changing the base

In `installedFeatures`, not in `BaseFeature.kt`:

| Wish | How |
|---|---|
| Hide a menu entry | `base = baseFeature.withoutMenuEntry(Screen.Profile::class)` |
| Own page behind the same route and entry | `baseFeature.withoutPage(Screen.Profile::class)` and `page<Screen.Profile> { … }` in a feature; with guest access also `guestContent` |
| Remove a page | both of the above; pages that open it have to go or change too |
| No bottom bar or side rail | `AppFeatures(…, showMenu = false)` |

## Going back

A sub page passes `onBack` to `ScreenHeader`, which shows a labelled back button. The system gesture on Android and
the **Escape** key on desktop do the same; on the first page they do nothing in the app. The page before keeps its
scroll position and its view models, also when the window is resized or the phone is turned meanwhile. Every menu
entry keeps the pages opened from it; a click on the selected entry returns to its first page. A click that comes from
a page that was already left does nothing.

Page transitions are those of the platform (a fade on Android, a slide on iOS, none on desktop) and stand still when
`LocalReduceMotion` is true.
