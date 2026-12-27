package org.structured_barebone.data.implementation

import org.structured_barebone.data.client.AppLog
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.prefs.BackingStoreException
import java.util.prefs.Preferences

/**
 * Data of installations from before the storage names followed the application id. It is moved, not copied, and only on
 * the first start under [applicationId], so it is handed over at most once.
 *
 * Only this template and products made from it by hand have such installations: `tools/setup` leaves this file, its test
 * and the places marked `setup:if template` out of a new product, which must never touch these names.
 */
internal class LegacyDesktopData(
    private val applicationId: String,
    private val baseDirectory: File?,
    private val preferencesRoot: Preferences,
) {
    /** A failure must not keep the app from starting: the user signs in again. */
    fun adopt() {
        try {
            // The node is created after this, so its absence marks the first start.
            if (preferencesRoot.nodeExists(applicationId)) return
            moveOldDirectory()
            moveOldPreferences()
        } catch (e: BackingStoreException) {
            AppLog.d("The old preferences could not be moved: $e")
        }
    }

    private fun moveOldDirectory() {
        try {
            val oldDirectory = appDataDirectory(DIRECTORY_NAME, baseDirectory)
            val directory = appDataDirectory(applicationId, baseDirectory)
            if (oldDirectory.isDirectory && !directory.exists()) Files.move(oldDirectory.toPath(), directory.toPath())
        } catch (e: IOException) {
            AppLog.d("The old data folder could not be moved: $e")
        }
    }

    private fun moveOldPreferences() {
        if (!preferencesRoot.nodeExists(PREFERENCES_NODE)) return
        val oldNode = preferencesRoot.node(PREFERENCES_NODE)
        val node = preferencesRoot.node(applicationId)
        oldNode.keys().forEach { key -> node.put(key, oldNode.get(key, "")) }
        node.flush()
        oldNode.removeNode()
    }

    private companion object {
        /** A product that shipped with other fixed names puts those here. */
        const val DIRECTORY_NAME = "StructuredBarebone"
        const val PREFERENCES_NODE = "org/structured_barebone/app"
    }
}
