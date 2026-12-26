package org.structured_barebone.data.implementation

import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.set
import kotlinx.coroutines.runBlocking
import org.structured_barebone.data.client.TokenStorage
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An update from the time when every desktop app wrote to the same fixed names. */
class LegacyDesktopDataTest {
    private val root: File = Files.createTempDirectory("legacy-desktop-data-test").toFile()
    private val preferences = InMemoryPreferences()

    private val template = DesktopIdentity("org.example.template", adoptsLegacyData = true)
    private val brandA = DesktopIdentity("com.example.a")

    /** One start of the app: opens the storage and reads the session from it. */
    private inner class Started(identity: DesktopIdentity) {
        val storage = DesktopStorage(identity, root, preferences)
        val tokens = TokenStorage(storage.settings, storage.secureKeyStore)
    }

    /** What an installation from before the names followed the application id left on the computer. */
    private fun oldInstallation(accessToken: String = "old-access") = runBlocking {
        val settings = PreferencesSettings(preferences.node("org/structured_barebone/app"))
        settings["language"] = "tr"
        TokenStorage(settings, JvmSecureKeyStore("StructuredBarebone", root)).save(accessToken, "old-refresh")
    }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun an_existing_installation_keeps_its_session_and_preferences_after_the_update() = runBlocking {
        oldInstallation()

        repeat(2) {
            val started = Started(template)
            assertTrue(started.tokens.isLoggedIn)
            assertEquals("old-access", started.tokens.accessToken())
            assertEquals("tr", started.storage.settings.getStringOrNull("language"))
        }
    }

    @Test
    fun a_brand_never_sees_the_old_data_and_leaves_it_for_its_owner() = runBlocking {
        oldInstallation()

        val brand = Started(brandA)
        assertFalse(brand.tokens.isLoggedIn)
        assertNull(brand.tokens.accessToken())
        assertNull(brand.storage.settings.getStringOrNull("language"))

        assertEquals("old-access", Started(template).tokens.accessToken())
    }

    @Test
    fun the_old_data_is_handed_over_only_once() = runBlocking {
        oldInstallation()
        Started(template)

        val second = Started(DesktopIdentity("org.example.other", adoptsLegacyData = true))

        assertFalse(second.tokens.isLoggedIn)
        assertNull(second.tokens.accessToken())
        assertFalse(File(root, "StructuredBarebone").exists())
        assertFalse(preferences.nodeExists("org/structured_barebone/app"))
    }

    @Test
    fun data_that_an_old_version_leaves_later_is_not_adopted() = runBlocking {
        Started(template)
        oldInstallation("someone-elses-access")

        val restarted = Started(template)

        assertFalse(restarted.tokens.isLoggedIn)
        assertNull(restarted.tokens.accessToken())
    }

    @Test
    fun the_app_starts_signed_out_when_the_old_preferences_cannot_be_read() {
        preferences.unreadable = true

        assertFalse(Started(template).tokens.isLoggedIn)
    }
}
