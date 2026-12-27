package org.structured_barebone.packages.images

import coil3.ColorImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.model.ServerException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AddressFetcherTest {
    private val asked = mutableListOf<String>()
    private var renewals = 0
    private val loaded = ImageFetchResult(ColorImage(), isSampled = false, dataSource = DataSource.NETWORK)

    /** Every address refuses with [status], except those that contain "good". */
    private suspend fun fetch(url: String, status: Int = 403, renew: (suspend () -> String?)? = { renewals++; "new" }) =
        AddressFetcher(ImageAddress(url, "k", renew)) {
            Fetcher {
                asked += it
                if ("good" in it) loaded else throw ServerException(status)
            }
        }.fetch()

    @Test
    fun an_expired_address_is_replaced_by_a_new_one() = runTest {
        assertEquals(loaded, fetch("old", renew = { "good" }))
        assertEquals(listOf("old", "good"), asked)
    }

    @Test
    fun a_new_address_is_asked_for_only_once() = runTest {
        assertEquals(403, assertFailsWith<ServerException> { fetch("old") }.status)
        assertEquals(1, renewals)
        assertEquals(listOf("old", "new"), asked)
    }

    @Test
    fun other_failures_and_a_valid_address_ask_for_nothing() = runTest {
        assertFailsWith<ServerException> { fetch("old", status = 404) }
        fetch("good")
        assertEquals(0, renewals)
    }

    @Test
    fun without_a_new_address_the_refusal_stays() = runTest {
        assertFailsWith<ServerException> { fetch("old", renew = { null }) }
        assertFailsWith<ServerException> { fetch("old", renew = null) }
        assertEquals(listOf("old", "old"), asked)
    }
}

class CacheNamesTest {
    private val tokens = InMemoryTokenProvider()
    private val names = CacheNames(tokens, emptyList())

    @Test
    fun the_key_names_the_image_whatever_its_signature() {
        val first = names.of(ImageAddress("https://s.test/a?sig=1", key = "file-1-v1"))
        val second = names.of(ImageAddress("https://s.test/a?sig=2", key = "file-1-v1"))

        assertEquals(first.text, second.text)
        assertTrue(first.mayBeStored)
        assertFalse("sig" in first.text)
    }

    @Test
    fun without_a_key_only_an_address_without_a_query_may_be_stored() {
        assertTrue(names.of(ImageAddress("https://s.test/a.png")).mayBeStored)

        val signed = names.of(ImageAddress("https://s.test/a.png?sig=secret"))
        assertFalse(signed.mayBeStored)
        assertFalse("secret" in signed.text)
        assertNotEquals(signed.text, names.of(ImageAddress("https://s.test/a.png?id=2")).text)
    }

    @Test
    fun every_session_has_names_of_its_own() = runTest {
        val avatar = ImageAddress("https://api.test/me/avatar", key = "avatar")
        val guest = names.of(avatar).text
        tokens.save("a", "a")
        val first = names.of(avatar).text
        assertTrue(names.belongsToCurrentSession(first))
        tokens.clear()
        tokens.save("b", "b")

        assertEquals(3, setOf(guest, first, names.of(avatar).text).size)
        assertFalse(names.belongsToCurrentSession(first))
    }
}
