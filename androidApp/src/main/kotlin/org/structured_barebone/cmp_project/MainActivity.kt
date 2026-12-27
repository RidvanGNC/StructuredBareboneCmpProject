package org.structured_barebone.cmp_project

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.AppInfo
import org.structured_barebone.data.client.AppLog

class StructuredBareboneApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppInfo.version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        AppLog.debug = debuggable
        val config = AppConfig(
            apiBaseUrl = BuildConfig.API_BASE_URL.ifBlank { null },
            accountMode = AccountMode.fromSetting(BuildConfig.ACCOUNT_MODE),
            debugBuild = debuggable,
            offlineNotice = BuildConfig.OFFLINE_NOTICE,
            defaultLanguage = AppConfig.languageFromSetting(BuildConfig.DEFAULT_LANGUAGE),
            updateUrl = BuildConfig.UPDATE_URL.ifBlank { null },
            linkHost = BuildConfig.LINK_HOST.ifBlank { null },
            linkScheme = BuildConfig.LINK_SCHEME.ifBlank { null },
        )
        startApp(config) {
            androidLogger(Level.INFO)
            androidContext(this@StructuredBareboneApplication)
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreated activity, and one opened from the list of recent apps, get the intent of an earlier start again.
        val isNewIntent = savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        if (isNewIntent) openLinkOf(intent)
        setContent {
            App()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLinkOf(intent)
    }

    private fun openLinkOf(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let(::openLink)
    }
}
