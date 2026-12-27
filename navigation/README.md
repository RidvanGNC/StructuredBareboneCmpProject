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

<!-- setup:if sample -->
`packages/sample` is a complete example.
<!-- setup:end -->

- **Page**: a route type and its content. The properties of the route are the parameters of the page. A page is not in
  the menu by itself. A sub page names the route of its menu entry as `parent`; that entry stays selected.
- **Menu entry**: opens a page. Smaller `order` first; the base uses 100 (home) and 200 (profile), the default is 1000.
- **Start page**: replaces the one of the base; one feature may name one. While the user may not see it, the app starts
  on the first menu entry. When the start page becomes visible, for example because the profile arrives late, the app goes
  there, but only while the user has not left that first page yet: another start page drops every open page and its input.
  For the same reason the start page of a restarted process stays until the permissions are known. When the user loses the
  start page in use, the app starts again on the first page that is left.
- **Slots** (`AppSlot`): `TOP_BAR` beside the actions of every `ScreenHeader`, `HOME` and `PROFILE` as sections. A
  product page that replaces one of these shows them with `FeatureSlot(AppSlot.HOME, navigator)`, which can also show
  something else while there is nothing (`empty`).
- **`AppNavigator`**: `open(route)`, `back()`, and `openTopLevel(route)`, which does the same as a click in the menu. Pass
  callbacks to the screens instead of the navigator, so they can be shown and tested alone.

`AppFeatures` refuses half a registration when the app starts and in the tests: a menu entry or start page without a
page, an unknown parent, two pages with one route or one link, a feature id its module does not declare. It also refuses
two modules of which one `excludes` the other (`FeatureModule`), because both replace the same part of the app.

## Who sees what

Pages, menu entries and slots may name a `featureId` and `permissions`. `FeatureAccess` (`:feature`) asks the
`FeatureVisibilityPolicy` and the `UserPermissions`; both have to agree. A part without a feature id goes with its
module. The menu follows the changes both report. A menu entry is also hidden while its page is. A page the user may not
see is not composed: whoever navigates to its route gets a "not available" page with a way back. While the permissions are
not known (`UserPermissions.known`), that page does not refuse anybody: it shows that it is loading or, when the server
cannot be reached, that it could not be loaded, with "Try again".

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

## Links

A link in a message or on a web page can open a page of the app. Off by default: a build takes links only when it names an
address of its own.

| Setting (Gradle property, brand key) | Environment | Meaning |
| --- | --- | --- |
| `linkHost` | `APP_LINK_HOST` | host of the `https` links, such as `app.example.invalid`: Android App Links and iOS universal links |
| `linkScheme` | `APP_LINK_SCHEME` | a scheme of the app's own, `exampleapp://notes/7`. For development and the desktop: any other app can claim the same one, so never let a server send such links with a secret |
| `linkPaths` | `APP_LINK_PATHS` | Android only: which paths of the host belong to the app, `/notes,/confirm-email`; every path that begins like that. Empty: all of them |

What the operator of the host has to publish is in `androidApp/README.md` and `iosApp/README.md`; for Windows see
`desktopApp/README.md`.

A page names the paths that open it. Use those of the web base where it has the same page:

```kotlin
page<NotePage>(parent = NotesPage::class, links = listOf("/notes/{id}")) { route, navigator -> … }
```

- A placeholder names a property of the route: text, a whole number, a boolean or an enum (by its name). Every property
  without a default value needs one. `/notes/new` wins over `/notes/{id}`, and so does a path of `signInLinks`. The query and the fragment are not read.
- `AppFeatures` refuses a path that does not fit its route, and two pages with the same path, when the app starts and in the tests.
- **Opening a page must not change anything on the server.** Anybody can write a link. Let the user press a button.

What the app does with a link (`AppLinks`):

- It takes only the configured host or scheme, at most 2048 characters, a declared path and values of the right type. A
  text that could change the address of a request (`..`, an encoded slash) is refused too. The user reads "This link cannot be
  opened", without a reason, and stays on the page. The bare address of the host only opens the app.
- `FeatureAccess` applies as for every navigation. A guest is asked to sign in for a closed page and continues there.
- It waits while the session is checked, while nobody is signed in, and behind an `AppGate`. A page the user may not see
  yet also waits for the answer to the permission request; any other opens at once. A new link replaces the waiting one. A
  waiting page survives a restarted process: its route is in the saved state, the link itself never is.
- **Who gets a waiting link:** the next one who signs in, also after a session that expired, because the person in front of
  the device opened it. When a user signs out on purpose it is forgotten.
- The page opens on top of the open one, so nothing the user has typed is lost. Back returns there; when the link has
  started the app, to the start page.
- The app writes no link into its log, and `AppLog` masks the values of a query and of a fragment.

`AppFeature.signInLinks` names links to pages around the sign-in, for example to reset a password. The sign-in screen of
the feature observes `AppLinks.signIn`, shows its page and takes the link over with `takeSignInLink()`. For a guest the shell opens
the sign-in first; somebody who is signed in is asked to sign out, and the link is dropped. Such a link can contain
a secret: keep it in memory only. `:packages:account` is the example.

The deep links of navigation-compose (`navDeepLink`, `handleDeepLink`) are not used. The library opens the link of the
Android activity by itself as soon as there is a graph, outside of the rules above, takes the path from the order of
the properties, and reads numbers such as `0x7`. It also has nothing for a link that has to wait.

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
entry keeps the pages opened from it, also below a page of another entry, for example of a link; a click on the
selected entry returns to its first page. A sub page that was opened over a page of another entry, such as a link over the
home page, is not one of them: only back returns to it, and a click on its menu entry opens the first page. A click that
comes from a page that was already left does nothing.

Page transitions are those of the platform (a fade on Android, a slide on iOS, none on desktop) and stand still when
`LocalReduceMotion` is true.
