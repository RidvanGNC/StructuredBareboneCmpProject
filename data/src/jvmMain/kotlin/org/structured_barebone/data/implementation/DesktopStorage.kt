package org.structured_barebone.data.implementation

import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.Settings
import org.structured_barebone.data.domain.SecureKeyStore
import java.io.File
import java.util.prefs.Preferences

/**
 * Who a desktop app is on this computer. Unlike Android and iOS, desktop systems do not separate the data of
 * two apps, so every storage name comes from the application id.
 *
 * @property applicationId id of the product, for example `com.example.product`.
 */
class DesktopIdentity(
    val applicationId: String,
    // setup:if template
    /**
     * True for the one app that takes over the data written under the fixed names used before the names followed the
     * id. That data does not say which product wrote it, so only an app without an id of its own (the unbranded
     * template), or a product that asks for it explicitly, may adopt it.
     */
    val adoptsLegacyData: Boolean = false,
    // setup:end
) {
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
 * the application id.
 *
 * @param baseDirectory parent of the data folder; the user's application data folder when null.
 */
class DesktopStorage(
    identity: DesktopIdentity,
    baseDirectory: File? = null,
    preferencesRoot: Preferences = Preferences.userRoot(),
) {
    // setup:if template
    init {
        if (identity.adoptsLegacyData) LegacyDesktopData(identity.applicationId, baseDirectory, preferencesRoot).adopt()
    }

    // setup:end
    val settings: Settings = PreferencesSettings(preferencesRoot.node(identity.applicationId))
    val secureKeyStore: SecureKeyStore = JvmSecureKeyStore(identity.applicationId, baseDirectory)
}
