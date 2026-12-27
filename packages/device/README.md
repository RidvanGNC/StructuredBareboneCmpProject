# Optional device package

Signs in with the key of the device instead of an account, for a backend with the `Devices` module (`--auth devices`). Nobody has
an email address or a password: whoever holds a paired device sees the data of its group. The base app does not depend on the
package; without it nothing of it is visible.

| Where | What |
| --- | --- |
| In place of the sign-in form | pair this device with a code, or start without one |
| Behind the profile page | create a code for another device, list the devices, remove one |

## Installing it

1. `implementation(project(":packages:device"))` in the `commonMain` dependencies of `composeApp/build.gradle.kts`.
2. One more entry in `installedFeatures` (`composeApp/.../InstalledFeatures.kt`):

```kotlin
val installedFeatures = AppFeatures(
    base = baseFeature,
    features = listOf(
        // the features that are already there
        deviceFeature(),
    ),
)
```

`scripts/setup.sh module add device` does both. `DeviceOptions` is the whole configuration. The server tells the app neither value, so
they have to agree with its settings:

| Option | Default | Setting of the backend |
| --- | --- | --- |
| `openRegistration` | `false` | `Devices:OpenRegistration`. The pairing screen also offers to start without a code, with a new, empty group. |
| `permissions` | none | `Devices:DefaultPermissions`. A page that declares a permission stays hidden unless it is named here. The server checks every request itself. |

**Not together with the account package.** Both replace the way to sign in, and its pages need an account. An app with both does not
start and says why (`excludes` in `FeatureModule`); the setup tool refuses the combination before that.

It needs a backend. With the sample accounts of a debug build the sign-in form of the base stays, and the profile page shows nothing of it.

## The first device

Without open registration the operator creates the first code with the migrator of the backend (`--new-device-code`). Every further code
comes from a paired device. When a group has lost its last device, only the operator can let somebody in again
(`--new-device-code --group <id>`); the package cannot.

## Rules it keeps

- **The key** is shown by the server once and never changes. It is kept only in the `SecureKeyStore`, where the base keeps the refresh
  token, and is sent only to `POST /devices/token`. It is stored before anything else happens, also when the user has left the
  screen; the first request of the app then gets the access token.
- **Only `devices.invalid_key` deletes the key.** Any other refusal, even a 401, leaves the device paired: a server that was set up
  wrongly for an hour must not lock everybody out for good.
- **Signing out removes the device from the group.** The app forgets the key in any case, and a device without a key would stay in the list and
  count against the limit (20 by default). The profile page says so above "Sign out". Without a connection the entry stays, and another
  device can remove it.
- **A removed device** works until its access token expires, 15 minutes at most. It finds out earlier when it opens the list or creates a code.
  It returns to the pairing screen with a message.
- **A pairing code** is as secret as the key. It has 43 characters, works once and for 10 minutes by default, and a newer code or the
  removal of any device makes it invalid. Codes stay in memory while their page is open: never in saved state, in a route or in a log. Android
  13 and later hide a copied code in the clipboard preview.
- **The suggested name** is the model or the system, not the name the owner gave the device: that one often contains a person's name.

## What the backend does not offer

- A short code, a QR code or a link. The user copies the code; the package brings no camera and no QR library.
- Whether open registration is on, and what a group may do. Hence the two options above.
- Renaming a device, or a new key for a paired one. Remove it and pair it again.
- A message to a removed device, or a way back into a group without a device, other than the operator.

## Tests

`DeviceContractTest` checks every call against `contracts/backend/v1.devices.json` with the reader from `data/src/contractTest`.
`DeviceSignInTest` in `:composeApp` installs the package and goes through the whole app against a fake server; that is why the tests of
`:composeApp`, and only they, depend on this module. `SignInPackagesTest` there shows that it is refused beside the account package.
It is not tested together with the tenant package.
