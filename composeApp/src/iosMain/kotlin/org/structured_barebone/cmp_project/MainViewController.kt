package org.structured_barebone.cmp_project

import androidx.compose.ui.window.ComposeUIViewController
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.AppInfo
import platform.Foundation.NSBundle
import kotlin.experimental.ExperimentalNativeApi

/**
 * Starts the shared code with the values of the app bundle (see `iosApp/README.md`). Swift calls it once at
 * launch. The name must not begin with `init`: Kotlin/Native exports such functions with a `do` prefix.
 *
 * Unverified: iOS targets cannot be built on the development machine used for this template.
 */
@OptIn(ExperimentalNativeApi::class)
fun startIosApp() {
    AppInfo.version = bundleText("CFBundleShortVersionString")
    val config = AppConfig(
        apiBaseUrl = bundleText("AppApiBaseUrl").ifBlank { null },
        accountMode = AccountMode.fromSetting(bundleText("AppAccountMode")),
        // Xcode's Release configuration links the release framework, where this is false.
        debugBuild = Platform.isDebugBinary,
        offlineNotice = bundleText("AppOfflineNotice").toBoolean(),
        defaultLanguage = AppConfig.languageFromSetting(bundleText("AppDefaultLanguage")),
        updateUrl = bundleText("AppUpdateUrl").ifBlank { null },
        linkHost = bundleText("AppLinkHost").ifBlank { null },
        linkScheme = bundleText("AppLinkScheme").ifBlank { null },
    )
    startApp(config)
}

/** Swift calls it for every link the system opens the app with, after [startIosApp]. */
fun openIosLink(link: String) = openLink(link)

fun MainViewController() = ComposeUIViewController {
    App()
}

private fun bundleText(key: String): String = NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String ?: ""
