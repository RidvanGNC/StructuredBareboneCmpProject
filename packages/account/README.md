# Optional account package

What users of an app with email and password do with their account themselves. The base app does not depend on it; without
it nothing of it is visible.

| Where | Pages |
| --- | --- |
| Around the sign-in screen | create an account, confirm the address, reset the password |
| Behind the profile page | change the password, active sessions, delete the account |

## Installing it

1. `implementation(project(":packages:account"))` in the `commonMain` dependencies of `composeApp/build.gradle.kts`.
2. One more entry in `installedFeatures` (`composeApp/.../InstalledFeatures.kt`):

```kotlin
val installedFeatures = AppFeatures(
    base = baseFeature,
    features = listOf(
        // the features that are already there
        accountFeature(),
    ),
)
```

`AccountOptions` is the whole configuration:

| Option | Default | Meaning |
| --- | --- | --- |
| `registration` | `true` | People can create an account. Without it the password and session pages stay, and so does the confirmation page, for accounts somebody else created. |
| `deletion` | `false` | Users can delete their account. **Waits for the backend**, see below. |

It needs a backend. With the sample accounts of a debug build the sign-in screen stays as it is, and a guest sees nothing on
the profile page. It registers the `SignInContent` of `:screen:login`; a product with a sign-in screen of its own cannot
use both. An app with the device package beside it does not start.

## What waits for the backend

- **Short code and link (BE-04).** The messages contain a user ID and a token of 43 characters today, and no link. The user
  copies the whole message into one field, and `MailedCode` finds both values in it. That class is the one place that knows
  the form of the message: a short code is added there and in the requests of `AccountRepository`. The app is ready for the
  link: with `linkHost` (`navigation/README.md`, "Links") `https://<linkHost>/confirm-email#userId=…&token=…` and
  `/reset-password#…` open the page with the field filled in, and the user presses the button. Paths and form are those of
  the web base.
- **Deleting an account (BE-11).** The endpoint does not exist. The client proposes `POST /api/v1/identity/delete-account`
  with `{"currentPassword": "..."}`, any 2xx as success, and `auth.current_password_invalid` for a wrong password. Address
  and request are in `AccountRepository.deleteAccount` only. Do not switch `deletion` on before the backend has it. App
  stores ask for this function in an app in which people can register.
- **The session of this device.** `GET /me/sessions` does not say which one belongs to the caller. The page says so before
  it ends a session. A field `current` is read already: that row gets a badge instead of the button.

## Rules it keeps

- Registering, asking for a new confirmation and asking for a password reset look the same whether or not the address has
  an account. Do not add a text that tells the difference.
- The length of a password (12 to 128 characters) is checked here to save a request. The server decides.
- Passwords, pasted messages and links are kept in memory only while their page is open, never in saved state, in a route or in a
  log, and are dropped when the server has accepted them. After the system ended the process the user types them again,
  or opens the link once more. A link does not name the address, so its confirmation page cannot send a new message; signing in
  with the unconfirmed address leads to the page that can.
- A link signs nobody out: somebody who is signed in is asked to do that first.
- A wrong current password is a 400 at its field and leaves the session alone.
- The server ends **all** sessions when the password changes, this one too; only its access token works for some minutes
  more. The app therefore signs out at once, on the normal way with all local clean-up, and says why. Deleting the account
  does the same. Leaving the page while the server is at work does not change that. The server's answer to that last sign-out does not matter.
- A device whose session was ended works until its access token expires, then it has to sign in again.

## Tests

`AccountContractTest` checks every call against `contracts/backend/v1.json` with the reader from
`data/src/contractTest`. `AccountPackageTest` in `:composeApp` installs the package and goes through the whole app against
`FakeIdentityServer`; that is why the tests of `:composeApp`, and only they, depend on this module. `InstalledPackagesTest` there runs it
together with the tenant and images packages.
