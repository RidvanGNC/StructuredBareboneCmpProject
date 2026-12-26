# Sign-in screen

Email and password sign-in against `POST /api/v1/identity/login` (see `contracts/backend/v1.json`). The app
shell shows it while the session state is signed out and replaces it as soon as the session opens, so
there is no navigation route. A guest opens it over a page (`AppNavigator.signIn`, `:navigation`). The form starts empty after every sign-out. "Wrong email or password" is shown only
for the code `auth.invalid_credentials`; any other 401 says that the server did not accept the request.

Enter signs in from both fields. A field the server refuses (`email`, `password`) is marked; every other error is shown
below the fields. The fields tell password managers what they are for; `ui/README.md` lists what works where.

The shell shows `SignInScreen`: this screen, or the `SignInContent` a product registers in Koin for another way to
sign in; see "Another way to sign in" in `data/README.md`.

Without accounts (`AppConfig.accounts`) the shell skips sign-in entirely. With accounts but without a backend, in debug
builds only, the screen lists the sample accounts with their passwords; a tap fills the form.

To build an app without sign-in, remove `:screen:login` and `:screen:profile`'s sign-out row, the
`SessionViewModel` gate in `composeApp/App.kt` and the identity calls in `:data`. Social sign-in,
password reset and two-factor are not part of the template; add them as an optional package.
