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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopStorageTest {
    private val root: File = Files.createTempDirectory("desktop-storage-test").toFile()
    private val preferences = InMemoryPreferences()

    private val template = DesktopIdentity("org.example.template", adoptsLegacyData = true)
    private val brandA = DesktopIdentity("com.example.a")
    private val brandB = DesktopIdentity("com.example.b")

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
    fun two_brands_on_one_computer_keep_separate_sessions_and_preferences() = runBlocking {
        val a = Started(brandA)
        a.tokens.save("access-a", "refresh-a")
        a.storage.settings["language"] = "tr"

        val b = Started(brandB)
        assertFalse(b.tokens.isLoggedIn.value)
        assertNull(b.tokens.accessToken())
        assertNull(b.storage.settings.getStringOrNull("language"))

        b.tokens.save("access-b", "refresh-b")
        assertEquals("access-a", Started(brandA).tokens.accessToken())
        b.tokens.clear()
        assertEquals("access-a", Started(brandA).tokens.accessToken())
        assertTrue(Started(brandA).tokens.isLoggedIn.value)
    }

    @Test
    fun an_existing_installation_keeps_its_session_and_preferences_after_the_update() = runBlocking {
        oldInstallation()

        repeat(2) {
            val started = Started(template)
            assertTrue(started.tokens.isLoggedIn.value)
            assertEquals("old-access", started.tokens.accessToken())
            assertEquals("tr", started.storage.settings.getStringOrNull("language"))
        }
    }

    @Test
    fun a_brand_never_sees_the_old_data_and_leaves_it_for_its_owner() = runBlocking {
        oldInstallation()

        val brand = Started(brandA)
        assertFalse(brand.tokens.isLoggedIn.value)
        assertNull(brand.tokens.accessToken())
        assertNull(brand.storage.settings.getStringOrNull("language"))

        assertEquals("old-access", Started(template).tokens.accessToken())
    }

    @Test
    fun the_old_data_is_handed_over_only_once() = runBlocking {
        oldInstallation()
        Started(template)

        val second = Started(DesktopIdentity("org.example.other", adoptsLegacyData = true))

        assertFalse(second.tokens.isLoggedIn.value)
        assertNull(second.tokens.accessToken())
        assertFalse(File(root, "StructuredBarebone").exists())
        assertFalse(preferences.nodeExists("org/structured_barebone/app"))
    }

    @Test
    fun data_that_an_old_version_leaves_later_is_not_adopted() = runBlocking {
        Started(template)
        oldInstallation("someone-elses-access")

        val restarted = Started(template)

        assertFalse(restarted.tokens.isLoggedIn.value)
        assertNull(restarted.tokens.accessToken())
    }

    @Test
    fun the_app_starts_signed_out_when_the_old_preferences_cannot_be_read() {
        preferences.unreadable = true

        assertFalse(Started(template).tokens.isLoggedIn.value)
    }

    @Test
    fun an_id_that_is_not_a_plain_name_is_rejected() {
        listOf("", "..", "../other", "com/example", "com.example app").forEach { id ->
            assertFailsWith<IllegalArgumentException>("id '$id'") { DesktopIdentity(id) }
        }
    }
}
