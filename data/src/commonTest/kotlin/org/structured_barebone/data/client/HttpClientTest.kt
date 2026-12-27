package org.structured_barebone.data.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.util.network.UnresolvedAddressException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import org.structured_barebone.data.model.ServerException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HttpClientTest {
    private val baseUrl = "https://api.test"
    private val refreshUrl = "$baseUrl/api/v1/identity/refresh"
    private val problemHeaders = headersOf(HttpHeaders.ContentType, "application/problem+json")
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    /** The client works on real dispatchers; virtual test time would expire its timeouts while it waits for them. */
    private fun realTime(block: suspend CoroutineScope.() -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    @AfterTest
    fun resetVersion() {
        AppInfo.version = ""
    }

    private fun MockRequestHandleScope.json(content: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(content, status, jsonHeaders)

    private fun options(
        provider: TokenProvider? = null,
        gate: UpdateGate? = null,
        maxRetries: Int = 2,
    ) = HttpClientOptions(
        tokenProvider = provider,
        apiBaseUrl = baseUrl,
        sessionMethod = AccountSessionMethod(AppConfig(baseUrl)),
        updateGate = gate,
        maxRetries = maxRetries,
        retryBaseDelayMillis = 1,
        retryJitterMillis = 0,
    )

    @Test
    fun problem_document_becomes_a_server_exception_with_its_fields() = realTime {
        val engine = MockEngine {
            respond(
                """{"title":"Conflict","status":409,"code":"stock.changed","traceId":"t-1","errors":{"qty":["too low"]}}""",
                HttpStatusCode.Conflict,
                problemHeaders,
            )
        }
        val error = assertFailsWith<ServerException> { createHttpClient(engine, options()).get("$baseUrl/items") }

        assertEquals(409, error.status)
        assertEquals("stock.changed", error.problem?.code)
        assertEquals("t-1", error.problem?.traceId)
        assertEquals(listOf("too low"), error.problem?.errors?.get("qty"))
    }

    @Test
    fun body_that_is_not_a_problem_document_gives_no_problem() = realTime {
        val engine = MockEngine { respond("<html>Bad gateway</html>", HttpStatusCode.NotFound) }
        val error = assertFailsWith<ServerException> { createHttpClient(engine, options()).get("$baseUrl/items") }

        assertEquals(404, error.status)
        assertNull(error.problem)
    }

    @Test
    fun every_request_carries_the_numeric_client_version() = realTime {
        AppInfo.version = "1.4.0-rc.1"
        var sent: String? = null
        val engine = MockEngine { request ->
            sent = request.headers[HttpDefaults.VERSION_HEADER]
            json("{}")
        }
        createHttpClient(engine, options()).get("$baseUrl/items")

        assertEquals("1.4.0", sent)
    }

    @Test
    fun builds_without_a_version_report_the_development_version() = realTime {
        var sent: String? = null
        val engine = MockEngine { request ->
            sent = request.headers[HttpDefaults.VERSION_HEADER]
            json("{}")
        }
        createHttpClient(engine, options()).get("$baseUrl/items")

        assertEquals(AppInfo.DEV_VERSION, sent)
    }

    @Test
    fun upgrade_required_response_opens_the_update_gate() = realTime {
        val gate = UpdateGate()
        val engine = MockEngine { respond("", HttpStatusCode.UpgradeRequired) }
        assertFailsWith<ServerException> { createHttpClient(engine, options(gate = gate)).get("$baseUrl/items") }

        assertTrue(gate.required.value)
    }

    @Test
    fun expired_access_token_is_refreshed_and_the_request_repeated() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val seen = mutableListOf<String?>()
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) {
                json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
            } else {
                seen += request.headers[HttpHeaders.Authorization]
                if (request.headers[HttpHeaders.Authorization] == "Bearer new-access") json("""{"ok":true}""")
                else respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            }
        }
        val response = createHttpClient(engine, options(provider)).get("$baseUrl/items")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(listOf<String?>("Bearer old-access", "Bearer new-access"), seen)
        assertEquals("refresh-2", provider.refreshToken())
    }

    @Test
    fun concurrent_unauthorized_requests_share_one_refresh() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        var refreshCalls = 0
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) {
                refreshCalls++
                json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
            } else if (request.headers[HttpHeaders.Authorization] == "Bearer new-access") {
                json("""{"ok":true}""")
            } else {
                respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            }
        }
        val client = createHttpClient(engine, options(provider))
        val statuses = (1..3).map { async { client.get("$baseUrl/items/$it").status } }.awaitAll()

        assertTrue(statuses.all { it == HttpStatusCode.OK })
        assertEquals(1, refreshCalls)
    }

    @Test
    fun rejected_refresh_token_ends_the_session() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) respond("", HttpStatusCode.Unauthorized)
            else respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
        }
        val error = assertFailsWith<ServerException> { createHttpClient(engine, options(provider)).get("$baseUrl/items") }

        assertEquals(401, error.status)
        assertFalse(provider.isLoggedIn)
        assertNull(provider.refreshToken())
    }

    @Test
    fun the_sign_in_method_decides_which_refusal_ends_the_session() = realTime {
        for ((endsWith, expected) in listOf(403 to null, 401 to "refresh-1")) {
            val provider = InMemoryTokenProvider("old-access", "refresh-1")
            val method = object : SessionMethod by AccountSessionMethod(AppConfig(baseUrl)) {
                override fun isRejection(error: ServerException) = error.status == endsWith
            }
            val engine = MockEngine { request ->
                if (request.url.toString() == refreshUrl) respond("", HttpStatusCode.Forbidden)
                else respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            }
            assertFails { createHttpClient(engine, options(provider).copy(sessionMethod = method)).get("$baseUrl/items") }

            assertEquals(expected, provider.refreshToken(), "ends with $endsWith")
        }
    }

    @Test
    fun network_failure_during_refresh_keeps_the_session() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        var refreshCalls = 0
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) {
                refreshCalls++
                throw IOException("offline")
            }
            respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
        }
        // The caller learns the real reason, not "unauthorized", which would read as an expired session.
        assertFailsWith<IOException> { createHttpClient(engine, options(provider)).get("$baseUrl/items") }

        assertEquals(1, refreshCalls, "a refresh is never repeated automatically")
        assertTrue(provider.isLoggedIn)
        assertNotNull(provider.refreshToken())
    }

    @Test
    fun token_is_not_sent_unprompted_to_other_hosts() = realTime {
        val provider = InMemoryTokenProvider("access", "refresh")
        var header: String? = "unset"
        val engine = MockEngine { request ->
            header = request.headers[HttpHeaders.Authorization]
            json("{}")
        }
        createHttpClient(engine, options(provider)).get("https://third-party.test/data")

        assertNull(header)
    }

    @Test
    fun token_is_sent_without_a_challenge_to_the_api_host() = realTime {
        val provider = InMemoryTokenProvider("access", "refresh")
        var header: String? = null
        val engine = MockEngine { request ->
            header = request.headers[HttpHeaders.Authorization]
            json("{}")
        }
        createHttpClient(engine, options(provider)).get("$baseUrl/items")

        assertEquals("Bearer access", header)
    }

    @Test
    fun idempotent_requests_are_retried_after_a_gateway_error() = realTime {
        var calls = 0
        val engine = MockEngine {
            calls++
            if (calls < 3) respond("", HttpStatusCode.ServiceUnavailable) else json("""{"ok":true}""")
        }
        val response = createHttpClient(engine, options()).get("$baseUrl/items")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(3, calls)
    }

    @Test
    fun post_requests_are_never_retried() = realTime {
        var calls = 0
        val engine = MockEngine {
            calls++
            respond("", HttpStatusCode.ServiceUnavailable)
        }
        assertFailsWith<ServerException> { createHttpClient(engine, options()).post("$baseUrl/items") }

        assertEquals(1, calls)
    }

    @Test
    fun a_host_name_that_cannot_be_resolved_is_tried_again_like_any_network_failure() = realTime {
        var calls = 0
        val engine = MockEngine {
            calls++
            if (calls < 3) throw UnresolvedAddressException() else json("{}")
        }
        createHttpClient(engine, options()).get("$baseUrl/items")

        assertEquals(3, calls)
    }

    @Test
    fun a_versioned_request_whose_answer_is_lost_goes_out_once() = realTime {
        val losses = listOf<MockRequestHandleScope.() -> HttpResponseData>(
            { throw IOException("connection reset") },
            { throw HttpRequestTimeoutException("url", 1) },
            { respond("", HttpStatusCode.GatewayTimeout) },
        )
        for (lose in losses) {
            val calls = mutableListOf<HttpMethod>()
            val engine = MockEngine { request ->
                calls += request.method
                lose()
            }
            val client = createHttpClient(engine, options())
            assertFails { client.put("$baseUrl/items/1") { header(HttpHeaders.IfMatch, "\"3\"") } }
            assertFails { client.delete("$baseUrl/items/1") { header(HttpHeaders.IfMatch, "\"3\"") } }

            assertEquals(listOf(HttpMethod.Put, HttpMethod.Delete), calls)
        }
    }

    @Test
    fun a_versioned_request_refused_for_its_token_is_repeated_with_the_same_version() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val versions = mutableListOf<String?>()
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) {
                json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
            } else {
                versions += request.headers[HttpHeaders.IfMatch]
                // The second answer is lost: from then on the server may have done it.
                if (request.headers[HttpHeaders.Authorization] == "Bearer new-access") throw IOException("connection reset")
                respond("", HttpStatusCode.Unauthorized, unauthorized)
            }
        }
        val client = createHttpClient(engine, options(provider))
        assertFailsWith<IOException> { client.put("$baseUrl/items/1") { header(HttpHeaders.IfMatch, "\"3\"") } }

        assertEquals(listOf<String?>("\"3\"", "\"3\""), versions)
    }

    @Test
    fun response_body_is_readable_after_a_successful_call() = realTime {
        val engine = MockEngine { json("""{"ok":true}""") }
        val response = createHttpClient(engine, options()).get("$baseUrl/items")

        assertEquals("""{"ok":true}""", response.bodyAsText())
    }

    @Test
    fun refresh_request_carries_the_refresh_token_in_its_body() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        var refreshBody = ""
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) {
                refreshBody = request.body.toByteArray().decodeToString()
                json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
            } else if (request.headers[HttpHeaders.Authorization] == "Bearer new-access") {
                json("{}")
            } else {
                respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            }
        }
        createHttpClient(engine, options(provider)).get("$baseUrl/items")

        assertEquals("""{"refreshToken":"refresh-1"}""", refreshBody)
    }

    private val unauthorized = headersOf(HttpHeaders.WWWAuthenticate, "Bearer")

    @Test
    fun a_temporary_refresh_failure_keeps_the_session() = realTime {
        for (status in listOf(408, 429, 500, 502, 503, 504)) {
            val provider = InMemoryTokenProvider("old-access", "refresh-1")
            val engine = MockEngine { request ->
                if (request.url.toString() == refreshUrl) respond("", HttpStatusCode.fromValue(status))
                else respond("", HttpStatusCode.Unauthorized, unauthorized)
            }
            assertFails { createHttpClient(engine, options(provider)).get("$baseUrl/items") }

            assertEquals("refresh-1", provider.refreshToken(), "session lost after a refresh answered $status")
        }
    }

    @Test
    fun a_refresh_that_times_out_keeps_the_session_and_the_next_request_tries_again() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val answering = MutableStateFlow(false)
        val engine = MockEngine { request ->
            when {
                request.url.toString() == refreshUrl -> {
                    if (!answering.value) awaitCancellation()
                    json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
                }
                request.headers[HttpHeaders.Authorization] == "Bearer new-access" -> json("{}")
                else -> respond("", HttpStatusCode.Unauthorized, unauthorized)
            }
        }
        val client = createHttpClient(engine, options(provider, maxRetries = 0).copy(requestTimeoutMillis = 200))

        assertFailsWith<IOException> { client.get("$baseUrl/items") }
        assertEquals("refresh-1", provider.refreshToken())

        answering.value = true
        assertTrue(eventually { runCatching { client.get("$baseUrl/items") }.isSuccess }, "the refresh was not tried again")
        assertEquals("refresh-2", provider.refreshToken())
    }

    @Test
    fun a_request_does_not_wait_forever_for_a_refresh_whose_answer_still_counts() = runTest {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val answer = CompletableDeferred<Unit>()
        val engine = MockEngine {
            answer.await()
            json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
        }
        val refresher = TokenRefresher(provider, AccountSessionMethod(AppConfig(baseUrl)), scope = backgroundScope) {
            HttpClient(engine) { installBasePlugins(options()) }
        }

        // Virtual time: the test skips the waiting time, not the refresh.
        val failure = assertFailsWith<RefreshFailedException> { refresher.refresh(assertNotNull(provider.tokens())) }
        assertIs<HttpRequestTimeoutException>(failure.reason)
        answer.complete(Unit)

        withContext(Dispatchers.Default) { assertTrue(eventually { provider.refreshToken() == "refresh-2" }) }
    }

    @Test
    fun a_refresh_continues_after_the_screen_that_caused_it_is_gone() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val refreshStarted = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) {
                refreshStarted.complete(Unit)
                answer.await()
                json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
            } else {
                respond("", HttpStatusCode.Unauthorized, unauthorized)
            }
        }
        val client = createHttpClient(engine, options(provider))
        val screen = launch { client.get("$baseUrl/items") }
        refreshStarted.await()
        screen.cancelAndJoin()
        answer.complete(Unit)

        assertTrue(eventually { provider.refreshToken() == "refresh-2" }, "the new token pair was lost")
    }

    @Test
    fun a_late_refresh_answer_does_not_bring_a_signed_out_session_back() = realTime {
        val provider = InMemoryTokenProvider("access-a", "refresh-a")
        val refreshStarted = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) {
                refreshStarted.complete(Unit)
                answer.await()
                json("""{"accessToken":"late-a","refreshToken":"late-refresh-a"}""")
            } else {
                respond("", HttpStatusCode.Unauthorized, unauthorized)
            }
        }
        val client = createHttpClient(engine, options(provider))
        val request = async { runCatching { client.get("$baseUrl/items") } }
        refreshStarted.await()
        provider.clear()
        provider.save("access-b", "refresh-b")
        answer.complete(Unit)
        request.await()

        assertEquals("access-b", provider.accessToken())
        assertEquals("refresh-b", provider.refreshToken())
    }

    @Test
    fun after_sign_out_no_token_is_sent_and_the_next_user_sends_only_their_own() = realTime {
        val provider = InMemoryTokenProvider("access-a", "refresh-a")
        val seen = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seen += request.headers[HttpHeaders.Authorization]
            json("{}")
        }
        val client = createHttpClient(engine, options(provider))

        client.get("$baseUrl/items")
        provider.clear()
        client.get("$baseUrl/items")
        provider.save("access-b", "refresh-b")
        client.get("$baseUrl/items")

        assertEquals(listOf("Bearer access-a", null, "Bearer access-b"), seen)
    }

    @Test
    fun a_challenge_from_another_server_never_gets_the_token() = realTime {
        val others = listOf(
            "https://third-party.test/data",
            "http://api.test/data",
            "https://api.test:8443/data",
            "https://api.test.evil.test/data",
            "https://api.test@evil.test/data",
        )
        for (url in others) {
            val provider = InMemoryTokenProvider("access", "refresh")
            val seen = mutableListOf<String?>()
            val engine = MockEngine { request ->
                seen += request.headers[HttpHeaders.Authorization]
                respond("", HttpStatusCode.Unauthorized, unauthorized)
            }
            assertFails { createHttpClient(engine, options(provider)).get(url) }

            assertEquals(listOf<String?>(null), seen, "requests sent to $url")
            assertEquals("refresh", provider.refreshToken())
        }
    }

    @Test
    fun a_redirect_does_not_carry_the_token_to_another_server() = realTime {
        for (target in listOf("https://third-party.test/file", "https://api.test:8443/file")) {
            val provider = InMemoryTokenProvider("access", "refresh")
            val seen = mutableMapOf<String, String?>()
            val engine = MockEngine { request ->
                seen[request.url.toString()] = request.headers[HttpHeaders.Authorization]
                if (request.url.toString() == target) json("{}")
                else respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, target))
            }
            createHttpClient(engine, options(provider)).get("$baseUrl/items")

            assertEquals("Bearer access", seen["$baseUrl/items"])
            assertTrue(target in seen)
            assertNull(seen[target], "token sent to $target")
        }
    }

    @Test
    fun the_client_version_goes_only_to_the_api() = realTime {
        val seen = mutableMapOf<String, String?>()
        val engine = MockEngine { request ->
            seen[request.url.toString()] = request.headers[HttpDefaults.VERSION_HEADER]
            when (request.url.toString()) {
                "$baseUrl/api/file" -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://third-party.test/file"))
                "$baseUrl/api/moved" -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "$baseUrl/api/items"))
                else -> json("{}")
            }
        }
        val client = createHttpClient(engine, options())
        for (url in listOf("$baseUrl/api/file", "$baseUrl/api/moved", "https://other.test/data")) client.get(url)

        assertEquals(
            mapOf(
                "$baseUrl/api/file" to AppInfo.DEV_VERSION,
                "https://third-party.test/file" to null,
                "$baseUrl/api/moved" to AppInfo.DEV_VERSION,
                "$baseUrl/api/items" to AppInfo.DEV_VERSION,
                "https://other.test/data" to null,
            ),
            seen,
        )
    }

    @Test
    fun only_the_api_itself_can_refuse_the_client_version() = realTime {
        val gate = UpdateGate()
        val engine = MockEngine { request ->
            if (request.url.toString() == "$baseUrl/file") respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://third-party.test/file"))
            else respond("", HttpStatusCode.UpgradeRequired)
        }
        val client = createHttpClient(engine, options(gate = gate))
        for (url in listOf("https://other.test/data", "$baseUrl/file")) {
            assertEquals(426, assertFailsWith<ServerException> { client.get(url) }.status)
            assertFalse(gate.required.value, "opened by $url")
        }
    }

    @Test
    fun an_unsupported_version_during_refresh_opens_the_update_gate_and_keeps_the_session() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val gate = UpdateGate()
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) respond("", HttpStatusCode.UpgradeRequired)
            else respond("", HttpStatusCode.Unauthorized, unauthorized)
        }
        assertFails { createHttpClient(engine, options(provider, gate)).get("$baseUrl/items") }

        assertTrue(gate.required.value)
        assertEquals("refresh-1", provider.refreshToken())
    }

    @Test
    fun an_unreadable_refresh_answer_keeps_the_session() = realTime {
        val provider = InMemoryTokenProvider("old-access", "refresh-1")
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) respond("<html>login</html>", HttpStatusCode.OK)
            else respond("", HttpStatusCode.Unauthorized, unauthorized)
        }
        assertFails { createHttpClient(engine, options(provider)).get("$baseUrl/items") }

        assertEquals("refresh-1", provider.refreshToken())
    }

    @Test
    fun a_bad_request_ends_the_session_only_when_the_api_itself_refuses_the_token() = realTime {
        val cases = mapOf(
            """{"status":400,"code":"validation.failed"}""" to null,
            "<html>400 Bad Request</html>" to "refresh-1",
        )
        for ((body, expected) in cases) {
            val provider = InMemoryTokenProvider("old-access", "refresh-1")
            val engine = MockEngine { request ->
                if (request.url.toString() == refreshUrl) respond(body, HttpStatusCode.BadRequest, problemHeaders)
                else respond("", HttpStatusCode.Unauthorized, unauthorized)
            }
            assertFails { createHttpClient(engine, options(provider)).get("$baseUrl/items") }

            assertEquals(expected, provider.refreshToken(), body)
        }
    }

    @Test
    fun a_request_of_the_previous_user_is_not_repeated_with_the_token_of_the_next() = realTime {
        val provider = InMemoryTokenProvider("access-a", "refresh-a")
        val seen = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seen += request.headers[HttpHeaders.Authorization]
            provider.clear()
            provider.save("access-b", "refresh-b")
            // First a retry after a gateway error, then the answer to the repeated request.
            respond("", if (seen.size == 1) HttpStatusCode.ServiceUnavailable else HttpStatusCode.Unauthorized, unauthorized)
        }
        assertFailsWith<ServerException> { createHttpClient(engine, options(provider)).get("$baseUrl/items") }

        assertEquals(listOf("Bearer access-a", null), seen)
        assertEquals("refresh-b", provider.refreshToken())
    }

    @Test
    fun the_token_stays_below_the_path_of_the_api_root() = realTime {
        val provider = InMemoryTokenProvider("access", "refresh")
        val seen = mutableMapOf<String, String?>()
        val engine = MockEngine { request ->
            seen[request.url.encodedPath] = request.headers[HttpHeaders.Authorization]
            if (request.url.encodedPath == "/shop/moved") respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/other/target"))
            else json("{}")
        }
        val client = createHttpClient(engine, options(provider).copy(apiBaseUrl = "$baseUrl/shop/"))
        listOf("/shop/items", "/shopping", "/other", "/shop/../other", "/shop/moved").forEach { client.get(baseUrl + it) }

        assertEquals(setOf("/shop/items", "/shop/moved"), seen.filterValues { it != null }.keys)
        assertTrue("/other/target" in seen)
    }

    /** Sends whatever [value] is at the moment and remembers the refused ones. */
    private class ChangingHeader(var value: String?) : SessionHeader {
        val refused = mutableListOf<String>()
        override val name = "X-Workspace"
        override fun valueFor(sessionId: Long) = value
        override fun onForbidden(value: String) {
            refused += value
        }
    }

    @Test
    fun a_session_header_keeps_the_value_the_request_was_started_with() = realTime {
        val header = ChangingHeader("a")
        val seen = mutableListOf<String?>()
        val engine = MockEngine { request ->
            if (request.url.toString() == refreshUrl) return@MockEngine json("""{"accessToken":"new-access","refreshToken":"refresh-2"}""")
            seen += request.headers["X-Workspace"]
            header.value = "b"
            // A retry after a gateway error, then the repetition with a new token.
            when (seen.size) {
                1 -> respond("", HttpStatusCode.ServiceUnavailable)
                2 -> respond("", HttpStatusCode.Unauthorized, unauthorized)
                else -> json("{}")
            }
        }
        val provider = InMemoryTokenProvider("access", "refresh")
        val client = createHttpClient(engine, options(provider).copy(sessionHeaders = listOf(header)))
        client.get("$baseUrl/items")
        client.get("$baseUrl/items")
        header.value = null
        client.get("$baseUrl/items")

        assertEquals(listOf("a", "a", "a", "b", null), seen)
    }

    @Test
    fun a_session_header_goes_only_where_the_token_goes() = realTime {
        val header = ChangingHeader("a")
        val seen = mutableMapOf<String, String?>()
        val engine = MockEngine { request ->
            seen[request.url.toString()] = request.headers["X-Workspace"]
            if (request.url.encodedPath == "/moved") respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://third-party.test/target"))
            else json("{}")
        }
        val provider = InMemoryTokenProvider("access", "refresh")
        val client = createHttpClient(engine, options(provider).copy(sessionHeaders = listOf(header)))
        client.get("$baseUrl/marked") { withoutSessionHeaders() }
        listOf("$baseUrl/items", "$baseUrl/moved", "https://third-party.test/data", "http://api.test/items").forEach { client.get(it) }
        provider.clear()
        client.get("$baseUrl/public")

        assertEquals(setOf("$baseUrl/items", "$baseUrl/moved"), seen.filterValues { it != null }.keys)
        assertEquals(7, seen.size)
    }

    @Test
    fun a_session_header_hears_which_value_was_forbidden() = realTime {
        val header = ChangingHeader("a")
        val engine = MockEngine { request ->
            header.value = "b"
            respond("", if (request.url.encodedPath == "/items") HttpStatusCode.Forbidden else HttpStatusCode.NotFound)
        }
        val client = createHttpClient(engine, options(InMemoryTokenProvider("access", "refresh")).copy(sessionHeaders = listOf(header)))
        assertFails { client.get("$baseUrl/items") }
        assertFails { client.get("$baseUrl/missing") }

        assertEquals(listOf("a"), header.refused)
    }

    private suspend fun eventually(condition: suspend () -> Boolean): Boolean =
        withTimeoutOrNull(2_000) {
            while (!condition()) delay(10)
            true
        } ?: false
}
