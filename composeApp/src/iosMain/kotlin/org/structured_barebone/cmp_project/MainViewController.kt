package org.structured_barebone.cmp_project

import androidx.compose.ui.window.ComposeUIViewController
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.AppInfo
import org.structured_barebone.di.initKoin
import platform.Foundation.NSBundle

/**
 * Starts the shared code with the values of the app bundle (see `iosApp/README.md`). Swift calls it once at
 * launch. The name must not begin with `init`: Kotlin/Native exports such functions with a `do` prefix.
 *
 * Unverified: iOS targets cannot be built on the development machine used for this template.
 */
fun startIosApp() {
    AppInfo.version = bundleText("CFBundleShortVersionString")
    initKoin(config = AppConfig(bundleText("AppApiBaseUrl").ifBlank { null }, updateUrl = bundleText("AppUpdateUrl").ifBlank { null }))
}

fun MainViewController() = ComposeUIViewController {
    App()
}

private fun bundleText(key: String): String = NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String ?: ""
