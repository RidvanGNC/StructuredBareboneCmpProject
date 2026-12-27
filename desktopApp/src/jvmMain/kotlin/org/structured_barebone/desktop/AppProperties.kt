package org.structured_barebone.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.implementation.DesktopIdentity
import java.awt.Dimension
import java.util.Properties

/** Identity and settings of this build, written into the jar by `desktopApp/build.gradle.kts`. */
class AppProperties(values: Properties) {
    val identity = DesktopIdentity(
        applicationId = values.getProperty("applicationId"),
        // setup:if template
        adoptsLegacyData = values.getProperty("adoptsLegacyData").toBoolean(),
        // setup:end
    )
    val name: String = values.getProperty("name")
    val version: String = values.getProperty("version")
    val apiBaseUrl: String? = values.getProperty("apiBaseUrl").ifBlank { null }
    val updateUrl: String? = values.getProperty("updateUrl").ifBlank { null }
    val accountMode: AccountMode? = AccountMode.fromSetting(values.getProperty("accountMode"))
    val offlineNotice: Boolean = values.getProperty("offlineNotice").toBoolean()
    val linkHost: String? = values.getProperty("linkHost").ifBlank { null }
    val linkScheme: String? = values.getProperty("linkScheme").ifBlank { null }
    val defaultLanguage = AppConfig.languageFromSetting(values.getProperty("defaultLanguage"))
    val windowSize: Dimension = parseSize(values.getProperty("windowSize"))
    val windowMinSize: Dimension = parseSize(values.getProperty("windowMinSize"))

    /** @param debugBuild true when the app was started from Gradle; the build file sets it only there. */
    fun config(debugBuild: Boolean = System.getProperty("app.debugBuild").toBoolean()) =
        AppConfig(
            apiBaseUrl = apiBaseUrl,
            updateUrl = updateUrl,
            accountMode = accountMode,
            debugBuild = debugBuild,
            offlineNotice = offlineNotice,
            linkHost = linkHost,
            linkScheme = linkScheme,
            defaultLanguage = defaultLanguage,
        )

    companion object {
        fun load() = AppProperties(
            Properties().apply { resource("app.properties")!!.reader().use(::load) },
        )
    }
}

/** The brand icon (`desktopIcon`), or null when the build has none. */
fun loadWindowIcon(): Painter? = resource("window-icon.ico")?.use { decodeIcon(it.readBytes()) }

fun decodeIcon(bytes: ByteArray): Painter = BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())

private fun resource(name: String) = AppProperties::class.java.getResourceAsStream("/desktop/$name")
