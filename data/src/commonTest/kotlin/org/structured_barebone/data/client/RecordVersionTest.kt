package org.structured_barebone.data.client

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RecordVersionTest {
    private val url = "https://api.test/items/1"

    @Test
    fun the_version_goes_back_as_the_server_sent_it_also_when_a_proxy_made_it_weak() = runTest {
        for (received in listOf("\"3\"", "W/\"3\"")) {
            var sent: String? = null
            val engine = MockEngine { request ->
                sent = request.headers[HttpHeaders.IfMatch]
                respond("lamp", HttpStatusCode.OK, headersOf(HttpHeaders.ETag, received))
            }
            val client = createHttpClient(engine)
            val record = client.get(url).versioned<String>()
            client.delete(url) { ifMatch(record.version) }

            assertEquals("lamp", record.value)
            assertEquals("\"3\"", sent)
        }
    }

    @Test
    fun a_record_without_a_version_is_not_accepted() = runTest {
        val client = createHttpClient(MockEngine { respond("lamp") })

        assertFailsWith<IllegalStateException> { client.get(url).versioned<String>() }
    }
}
