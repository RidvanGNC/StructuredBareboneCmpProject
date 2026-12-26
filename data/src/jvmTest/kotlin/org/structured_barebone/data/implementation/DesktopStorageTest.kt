package org.structured_barebone.data.implementation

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

    private val brandA = DesktopIdentity("com.example.a")
    private val brandB = DesktopIdentity("com.example.b")

    /** One start of the app: opens the storage and reads the session from it. */
    private inner class Started(identity: DesktopIdentity) {
        val storage = DesktopStorage(identity, root, preferences)
        val tokens = TokenStorage(storage.settings, storage.secureKeyStore)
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
        assertFalse(b.tokens.isLoggedIn)
        assertNull(b.tokens.accessToken())
        assertNull(b.storage.settings.getStringOrNull("language"))

        b.tokens.save("access-b", "refresh-b")
        assertEquals("access-a", Started(brandA).tokens.accessToken())
        b.tokens.clear()
        assertEquals("access-a", Started(brandA).tokens.accessToken())
        assertTrue(Started(brandA).tokens.isLoggedIn)
    }

    @Test
    fun an_id_that_is_not_a_plain_name_is_rejected() {
        listOf("", "..", "../other", "com/example", "com.example app").forEach { id ->
            assertFailsWith<IllegalArgumentException>("id '$id'") { DesktopIdentity(id) }
        }
    }
}
