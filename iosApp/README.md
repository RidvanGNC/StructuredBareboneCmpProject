# iOS entry point

`iosApp` is the Xcode project around the shared `ComposeApp` framework. The template is developed on Windows
and does not test iOS. Build the app and run its tests on your own Mac, or let the `ios` job of `ci.yml` do it in your GitHub
repository, without signing and for the simulator. **Nobody has opened the app yet:** try it on a simulator and a signed build
on a device before a release.

## Name, id, version and backend address

They come from the same settings as Android and desktop (`gradle.properties`, the optional brand file,
`-PapiBaseUrl` or `APP_API_BASE_URL`, `-PaccountMode` or `APP_ACCOUNT_MODE`, `-PofflineNotice` or `APP_OFFLINE_NOTICE`, `APP_VERSION_NAME`). Xcode cannot read those, so a Gradle task writes them
into `Configuration/Generated.xcconfig` (not committed). Run it before the first Xcode build and again after a
change; without it the app uses the defaults in `Configuration/Config.xcconfig` and has no backend.

```bash
./gradlew generateIosConfig -PapiBaseUrl=http://localhost:5080                      # backend on this Mac
./gradlew generateIosConfig -PbrandFile=branding/product.properties -PapiBaseUrl=https://api.example.com
```

| Setting | Read as |
| --- | --- |
| `APP_DISPLAY_NAME` | launcher label |
| `PRODUCT_BUNDLE_IDENTIFIER` | the application id with `-` for `_`, which Apple does not allow |
| `MARKETING_VERSION`, `CURRENT_PROJECT_VERSION` | bundle version; the app reports it to the server (`AppInfo`) |
| `APP_API_BASE_URL` | `AppApiBaseUrl` in `Info.plist`; read by `startIosApp()` |
| `APP_UPDATE_URL` | `AppUpdateUrl` in `Info.plist`; `-PupdateUrl`, the App Store page the "update required" screen opens; https only (not `itms-apps://`), iOS opens such a page in the App Store |
| `APP_ACCOUNT_MODE` | `AppAccountMode` in `Info.plist`; sample accounts exist in Xcode's Debug configuration only |
| `APP_OFFLINE_NOTICE` | `AppOfflineNotice` in `Info.plist` |
| `APP_LINK_HOST`, `APP_LINK_SCHEME` | `AppLinkHost`, `AppLinkScheme` in `Info.plist`; `-PlinkHost`, `-PlinkScheme` or the brand file, see "Links" |
| `APP_DEFAULT_LANGUAGE` | `AppDefaultLanguage` in `Info.plist`; `-PdefaultLanguage`. iOS picks the language at launch, so the very first start may still show the one of the device |

`TEAM_ID` in `Config.xcconfig` is your Apple developer team. `NSAllowsLocalNetworking` in `Info.plist` lets the
app reach a backend on the local network over plain http; addresses on the internet still need https. Unlike the
Android setting it applies to release builds too.

## Links

What a link opens is in `navigation/README.md`, "Links". `onOpenURL` in `iOSApp.swift` passes every link to the shared code.

- **Universal links.** With `linkHost`, `generateIosConfig` also sets `CODE_SIGN_ENTITLEMENTS` to
  `Configuration/Links.entitlements` (`applinks:<linkHost>`). The app id needs the capability "Associated Domains" in the Apple
  developer account, or signing fails. The operator of the host publishes
  `https://<linkHost>/.well-known/apple-app-site-association`, without a redirect and as `application/json`. It also
  says which paths belong to the app; `linkPaths` has no effect here:

```json
{ "applinks": { "details": [{
  "appIDs": ["<team id>.<bundle id>"],
  "components": [{ "/": "/confirm-email" }, { "/": "/reset-password" }]
}] } }
```

- **Own scheme.** `linkScheme` is registered through `Info.plist`, which cannot leave the entry out. Without a scheme it
  registers the bundle id, and the app ignores those links.

## Notes

- Kotlin/Native exports functions whose name starts with `init` with a `do` prefix, so the start function is
  called `startIosApp`. `IosHostRulesTest` in `:composeApp` checks the calls from Swift.
- iOS reads the app language at launch. `languageChangeNeedsRestart` (`:shared`) is true here, and the profile
  screen tells the user to open the app again.
