package org.structured_barebone.packages.images

import coil3.network.NetworkRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondRedirect
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpRequestPipeline
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.IOException
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.HttpDefaults
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.model.ServerException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which server gets which header, with the HTTP client of the app. */
class ImageNetworkClientTest {
    private val requests = mutableListOf<HttpRequestData>()

    /** The client works on real dispatchers; virtual test time would expire its timeouts while it waits for them. */
    private fun realTime(block: suspend CoroutineScope.() -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    private fun client(backend: String = "https://api.test"): ImageNetworkClient {
        val config = AppConfig(backend)
        val engine = MockEngine { request ->
            requests += request
            val url = request.url
            when {
                url.encodedPath.startsWith("/to-storage") -> respondRedirect("https://storage.test/file?X-Amz-Signature=s1")
                url.encodedPath.startsWith("/to-http") -> respondRedirect("http://storage.test/file")
                url.encodedPath.startsWith("/refused") -> respond("<Error/>", HttpStatusCode.Forbidden)
                else -> respond(byteArrayOf(1, 2, 3), headers = headersOf(HttpHeaders.ContentType, "image/png"))
            }
        }
        val http = createHttpClient(
            engine,
            HttpClientOptions(InMemoryTokenProvider("access", "refresh"), backend, AccountSessionMethod(config), maxRetries = 0),
        )
        // Stands for the header that a tenant package adds.
        http.requestPipeline.intercept(HttpRequestPipeline.State) { context.headers["X-Tenant"] = "t1" }
        return ImageNetworkClient(http, ImageServers(config))
    }

    private suspend fun ImageNetworkClient.load(url: String): ByteArray = executeRequest(NetworkRequest(url)) { response ->
        Buffer().also { response.body!!.writeTo(it) }.readByteArray()
    }

    private fun assertKnowsNothing(request: HttpRequestData) =
        assertEquals(setOf(HttpHeaders.Accept), request.headers.names(), "headers of the request to ${request.url.host}")

    @Test
    fun an_image_of_the_own_backend_is_loaded_with_the_session() = realTime {
        assertEquals(3, client().load("https://api.test/files/1").size)

        val request = requests.single()
        assertEquals("Bearer access", request.headers[HttpHeaders.Authorization])
        assertEquals("image/*", request.headers[HttpHeaders.Accept])
        assertNotNull(request.headers[HttpDefaults.VERSION_HEADER])
        assertEquals("t1", request.headers["X-Tenant"])
    }

    @Test
    fun another_server_learns_nothing_about_the_app() = realTime {
        client().load("https://storage.test/file?X-Amz-Signature=s1")

        assertKnowsNothing(requests.single())
    }

    @Test
    fun a_redirect_to_another_server_takes_no_header_along() = realTime {
        client().load("https://api.test/to-storage")

        assertEquals(listOf("api.test", "storage.test"), requests.map { it.url.host })
        assertEquals("Bearer access", requests.first().headers[HttpHeaders.Authorization])
        assertKnowsNothing(requests.last())
    }

    @Test
    fun a_signature_arrives_unchanged() = realTime {
        val query = "X-Amz-Credential=AKIA%2F20261226%2Feu&X-Amz-SignedHeaders=host%3Bx&X-Amz-Signature=a%2Bb"
        client().load("https://storage.test/items/a%20b.png?$query")

        assertEquals("https://storage.test/items/a%20b.png?$query", requests.single().url.toString())
    }

    @Test
    fun plain_http_is_refused_unless_the_backend_uses_it() = realTime {
        assertFailsWith<IllegalArgumentException> { client().load("http://storage.test/file") }
        assertFails { client().load("https://api.test/to-http") }
        assertTrue(requests.none { it.url.protocol.name == "http" })

        client(backend = "http://localhost:8080").load("http://localhost:9000/file")
        assertEquals("localhost", requests.last().url.host)
    }

    @Test
    fun a_refusal_is_reported_with_its_status() = realTime {
        assertEquals(403, assertFailsWith<ServerException> { client().load("https://storage.test/refused") }.status)
    }

    @Test
    fun a_download_beyond_the_limit_is_stopped() = realTime {
        val sink = Buffer()
        val body = LimitedBody(ByteReadChannel(ByteArray(100_000)), maxBytes = 50_000)

        assertFailsWith<IOException> { body.writeTo(sink) }
        assertTrue(sink.size <= 50_000)
        assertNull(runCatching { LimitedBody(ByteReadChannel(ByteArray(50_000)), maxBytes = 50_000).writeTo(sink) }.exceptionOrNull())
    }
}
