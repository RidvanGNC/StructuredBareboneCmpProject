package org.structured_barebone.data.implementation

import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.Settings
import org.structured_barebone.data.client.AppLog
import org.structured_barebone.data.domain.SecureKeyStore
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.prefs.BackingStoreException
import java.util.prefs.Preferences

/**
 * Who a desktop app is on this computer. Unlike Android and iOS, desktop systems do not separate the data of
 * two apps, so every storage name comes from the application id.
 *
 * @property applicationId id of the product, for example `com.example.product`.
 * @property adoptsLegacyData true for the one app that takes over the data written under the fixed names used
 * before the names followed the id. That data does not say which product wrote it, so only an app without an id
 * of its own (the unbranded template), or a product that asks for it explicitly, may adopt it.
 */
class DesktopIdentity(val applicationId: String, val adoptsLegacyData: Boolean = false) {
    init {
        require(applicationId.length <= Preferences.MAX_NAME_LENGTH && ID_PATTERN.matches(applicationId)) {
            "Not an application id: '$applicationId'"
        }
    }

    /** The folder for the files of this app and user. */
    val dataDirectory: File get() = appDataDirectory(applicationId)

    private companion object {
        val ID_PATTERN = Regex("""[A-Za-z0-9_-]+(\.[A-Za-z0-9_-]+)*""")
    }
}

/**
 * The preferences and the secure store of one desktop app: preferences node and data folder are both named after
 * the application id. Data under the old fixed names is moved, not copied, and only on the first start under the
 * id, so it is handed over at most once.
 *
 * @param baseDirectory parent of the data folder; the user's application data folder when null.
 */
class DesktopStorage(
    private val identity: DesktopIdentity,
    private val baseDirectory: File? = null,
    private val preferencesRoot: Preferences = Preferences.userRoot(),
) {
    init {
        if (identity.adoptsLegacyData) adoptLegacyData()
    }

    val settings: Settings = PreferencesSettings(preferencesRoot.node(identity.applicationId))
    val secureKeyStore: SecureKeyStore = JvmSecureKeyStore(identity.applicationId, baseDirectory)

    /** A failure must not keep the app from starting: the user signs in again. */
    private fun adoptLegacyData() {
        try {
            // The node is created after this, so its absence marks the first start.
            if (preferencesRoot.nodeExists(identity.applicationId)) return
            moveOldDirectory()
            moveOldPreferences()
        } catch (e: BackingStoreException) {
            AppLog.d("The old preferences could not be moved: $e")
        }
    }

    private fun moveOldDirectory() {
        try {
            val oldDirectory = appDataDirectory(LEGACY_DIRECTORY_NAME, baseDirectory)
            val directory = appDataDirectory(identity.applicationId, baseDirectory)
            if (oldDirectory.isDirectory && !directory.exists()) Files.move(oldDirectory.toPath(), directory.toPath())
        } catch (e: IOException) {
            AppLog.d("The old data folder could not be moved: $e")
        }
    }

    private fun moveOldPreferences() {
        if (!preferencesRoot.nodeExists(LEGACY_PREFERENCES_NODE)) return
        val oldNode = preferencesRoot.node(LEGACY_PREFERENCES_NODE)
        val node = preferencesRoot.node(identity.applicationId)
        oldNode.keys().forEach { key -> node.put(key, oldNode.get(key, "")) }
        node.flush()
        oldNode.removeNode()
    }

    private companion object {
        /** A product that shipped with other fixed names puts those here. */
        const val LEGACY_DIRECTORY_NAME = "StructuredBarebone"
        const val LEGACY_PREFERENCES_NODE = "org/structured_barebone/app"
    }
}
