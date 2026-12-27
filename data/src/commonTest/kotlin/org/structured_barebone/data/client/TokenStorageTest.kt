package org.structured_barebone.data.client

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TokenStorageTest {
    private fun dump(settings: MapSettings) =
        settings.keys.joinToString("|") { "$it=${settings.getStringOrNull(it) ?: settings.getBooleanOrNull(it)}" }

    @Test
    fun tokens_are_saved_read_and_cleared() = runTest {
        val storage = TokenStorage(MapSettings(), InMemorySecureKeyStore())
        assertFalse(storage.isLoggedIn)

        storage.save("access-1", "refresh-1")

        assertEquals("access-1", storage.accessToken())
        assertEquals("refresh-1", storage.refreshToken())
        assertTrue(storage.isLoggedIn)

        storage.clear()

        assertNull(storage.accessToken())
        assertNull(storage.refreshToken())
        assertFalse(storage.isLoggedIn)
    }

    @Test
    fun plain_settings_never_contain_the_tokens() = runTest {
        val settings = MapSettings()
        TokenStorage(settings, InMemorySecureKeyStore()).save("secret-access", "secret-refresh")

        val content = dump(settings)

        assertFalse(content.contains("secret-access"), content)
        assertFalse(content.contains("secret-refresh"), content)
        assertTrue(content.contains("has_session"), content)
    }

    @Test
    fun a_new_instance_restores_the_session_from_the_secure_store() = runTest {
        val settings = MapSettings()
        val keys = InMemorySecureKeyStore()
        TokenStorage(settings, keys).save("a", "r")

        val reopened = TokenStorage(settings, keys)

        assertTrue(reopened.isLoggedIn)
        assertEquals("a", reopened.accessToken())
        assertEquals("r", reopened.refreshToken())
    }

    @Test
    fun an_unreadable_secure_store_ends_the_session_instead_of_crashing() = runTest {
        val settings = MapSettings("has_session" to true)
        val storage = TokenStorage(settings, InMemorySecureKeyStore())
        assertTrue(storage.isLoggedIn)

        assertNull(storage.accessToken())

        assertFalse(storage.isLoggedIn)
        assertFalse(settings.hasKey("has_session"))
    }

    @Test
    fun a_corrupt_secure_entry_ends_the_session() = runTest {
        val settings = MapSettings("has_session" to true)
        val keys = InMemorySecureKeyStore().also { it.save("session", "not json".encodeToByteArray()) }
        val storage = TokenStorage(settings, keys)

        assertNull(storage.refreshToken())

        assertFalse(storage.isLoggedIn)
    }

    @Test
    fun saving_again_replaces_the_old_tokens() = runTest {
        val storage = TokenStorage(MapSettings(), InMemorySecureKeyStore())
        storage.save("a1", "r1")
        storage.save("a2", "r2")

        assertEquals("a2", storage.accessToken())
        assertEquals("r2", storage.refreshToken())
    }

    @Test
    fun a_failed_write_does_not_report_a_session() = runTest {
        val failing = object : org.structured_barebone.data.domain.SecureKeyStore {
            override suspend fun load(key: String): ByteArray? = null
            override suspend fun save(key: String, bytes: ByteArray) = error("write failed")
            override suspend fun clear(key: String) = Unit
        }
        val storage = TokenStorage(MapSettings(), failing)

        val failure = runCatching { storage.save("a", "r") }

        assertTrue(failure.isFailure)
        assertFalse(storage.isLoggedIn)
        assertNull(storage.accessToken())
    }

    @Test
    fun renewed_tokens_belong_to_the_session_they_were_issued_for() = runTest {
        val settings = MapSettings()
        val keys = InMemorySecureKeyStore()
        val storage = TokenStorage(settings, keys)
        storage.save("a1", "ra1")
        val sessionA = assertNotNull(storage.sessionId.value)

        assertTrue(storage.renew(SessionTokens(sessionA, "a2", "ra2")))
        assertEquals("a2", storage.accessToken())
        assertEquals(sessionA, storage.sessionId.value)

        storage.clear()
        assertFalse(storage.renew(SessionTokens(sessionA, "a3", "ra3")))
        assertNull(storage.accessToken())

        storage.save("b1", "rb1")
        assertFalse(storage.renew(SessionTokens(sessionA, "a3", "ra3")))
        storage.beginSignOut(sessionA)
        storage.clear(sessionA)
        assertEquals("b1", storage.accessToken())
        assertEquals("b1", TokenStorage(settings, keys).accessToken(), "a late sign-out must not end the next session")
    }

    @Test
    fun a_session_id_is_never_used_again_even_after_a_restart() = runTest {
        val settings = MapSettings("has_session" to true)
        val keys = InMemorySecureKeyStore()
        val ids = mutableListOf(assertNotNull(TokenStorage(settings, keys).sessionId.value))
        repeat(2) {
            val storage = TokenStorage(settings, keys)
            storage.clear()
            val announced = storage.nextSessionId
            assertEquals(announced, TokenStorage(settings, keys).nextSessionId, "a guest keeps it after a restart")
            storage.save("a", "r")
            ids += assertNotNull(storage.sessionId.value)
            assertEquals(announced, ids.last())
        }

        assertEquals(ids.distinct(), ids)
        assertEquals(ids.last(), TokenStorage(settings, keys).sessionId.value)
    }

    @Test
    fun a_failing_store_neither_loses_a_renewed_pair_nor_blocks_the_sign_out() = runTest {
        var broken = false
        val inner = InMemorySecureKeyStore()
        val keys = object : org.structured_barebone.data.domain.SecureKeyStore {
            override suspend fun load(key: String): ByteArray? = inner.load(key)
            override suspend fun save(key: String, bytes: ByteArray) = if (broken) error("disk full") else inner.save(key, bytes)
            override suspend fun clear(key: String) = if (broken) error("disk error") else inner.clear(key)
        }
        val settings = MapSettings()
        val storage = TokenStorage(settings, keys)
        storage.save("a1", "r1")
        broken = true

        assertTrue(storage.renew(SessionTokens(assertNotNull(storage.sessionId.value), "a2", "r2")))
        assertEquals("r2", storage.refreshToken())

        storage.clear()
        assertFalse(storage.isLoggedIn)
        assertNull(TokenStorage(settings, keys).accessToken())
    }
}
