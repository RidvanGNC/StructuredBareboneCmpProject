package org.structured_barebone.data.client

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.model.ProblemDetails
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.FormErrors
import org.structured_barebone.shared.model.TextCodes
import org.structured_barebone.shared.model.toFormErrors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ErrorMappingAndInfoTest {
    @AfterTest
    fun resetVersion() {
        AppInfo.version = ""
    }

    @Test
    fun statuses_map_to_error_kinds() {
        assertEquals(ErrorKind.VALIDATION, errorKindForStatus(400))
        assertEquals(ErrorKind.VALIDATION, errorKindForStatus(422))
        assertEquals(ErrorKind.UNAUTHORIZED, errorKindForStatus(401))
        assertEquals(ErrorKind.FORBIDDEN, errorKindForStatus(403))
        assertEquals(ErrorKind.NOT_FOUND, errorKindForStatus(404))
        assertEquals(ErrorKind.TIMEOUT, errorKindForStatus(408))
        assertEquals(ErrorKind.TIMEOUT, errorKindForStatus(504))
        assertEquals(ErrorKind.CONFLICT, errorKindForStatus(409))
        assertEquals(ErrorKind.VERSION_CONFLICT, errorKindForStatus(412))
        assertEquals(ErrorKind.UPDATE_REQUIRED, errorKindForStatus(426))
        assertEquals(ErrorKind.UNEXPECTED, errorKindForStatus(428))
        assertEquals(ErrorKind.RATE_LIMITED, errorKindForStatus(429))
        assertEquals(ErrorKind.SERVER, errorKindForStatus(500))
        assertEquals(ErrorKind.SERVER, errorKindForStatus(503))
        assertEquals(ErrorKind.UNEXPECTED, errorKindForStatus(418))
    }

    @Test
    fun server_exception_keeps_problem_fields_as_data() {
        val problem = ProblemDetails(
            title = "Unprocessable",
            detail = "Quantity is below the minimum",
            code = "order.quantity",
            traceId = "trace-9",
            errors = mapOf("quantity" to listOf("min 1")),
        )
        val error = ServerException(422, problem).toAppError()

        assertEquals(ErrorKind.VALIDATION, error.kind)
        assertEquals("order.quantity", error.code)
        assertEquals(422, error.status)
        assertEquals("trace-9", error.traceId)
        assertEquals("Quantity is below the minimum", error.detail)
        assertEquals(listOf("min 1"), error.fieldErrors["quantity"])
    }

    @Test
    fun a_code_can_say_more_than_its_status() {
        fun kindOf(code: String) = ServerException(409, ProblemDetails(code = code)).toAppError().kind

        assertEquals(ErrorKind.CONFLICT, kindOf("catalog.item.sku_conflict"))
        assertEquals(ErrorKind.VERSION_CONFLICT, kindOf("persistence.concurrency_conflict"))
        assertEquals(ErrorKind.TIMEOUT, kindOf("request.idempotency_in_progress"))
    }

    @Test
    fun the_waiting_time_of_the_server_reaches_the_error() = runTest {
        for (status in listOf(HttpStatusCode.TooManyRequests, HttpStatusCode.Conflict)) {
            val engine = MockEngine { respond("", status, headersOf(HttpHeaders.RetryAfter, "7")) }
            val failure = assertFailsWith<ServerException> { createHttpClient(engine).get("https://api.test/items") }

            assertEquals(7, failure.toAppError().retryAfterSeconds)
        }
    }

    @Test
    fun retry_after_is_a_number_of_seconds_or_a_date() {
        val now = 1_445_412_479_500 // Wed, 21 Oct 2015 07:27:59.5 GMT

        assertEquals(120, parseRetryAfter(" 120 ", now))
        assertEquals(1, parseRetryAfter("Wed, 21 Oct 2015 07:28:00 GMT", now), "rounded up, never too early")
        assertEquals(0, parseRetryAfter("Wed, 21 Oct 2015 07:00:00 GMT", now))
        for (header in listOf(null, "", "-5", "soon")) assertNull(parseRetryAfter(header, now), "$header")
    }

    @Test
    fun a_refused_request_marks_the_fields_named_in_the_answer() {
        val body = """{"title":"Validation","status":400,"code":"validation.failed","traceId":"t-1",
            "errors":{"price":["Text of the server"],"address.postCode":["Text of the server"]}}"""

        val errors = ServerException(400, apiJson.decodeFromString<ProblemDetails>(body)).toAppError()
            .toFormErrors("name", "price", "address.postCode")

        val invalid = CodedText(TextCodes.FIELD_INVALID)
        assertEquals(FormErrors(mapOf("price" to invalid, "address.postCode" to invalid)), errors)
    }

    @Test
    fun header_version_uses_the_numeric_part_only() {
        AppInfo.version = "2.0.1-debug"
        assertEquals("2.0.1", AppInfo.headerVersion())
        AppInfo.version = "3.1"
        assertEquals("3.1", AppInfo.headerVersion())
    }

    @Test
    fun header_version_falls_back_to_the_development_version() {
        AppInfo.version = ""
        assertEquals(AppInfo.DEV_VERSION, AppInfo.headerVersion())
        AppInfo.version = "snapshot"
        assertEquals(AppInfo.DEV_VERSION, AppInfo.headerVersion())
    }

    @Test
    fun addresses_are_built_from_the_root_the_prefix_and_the_identity_path() {
        val config = AppConfig("https://api.test/", apiPrefix = "/v2", identityPath = "/auth")

        assertEquals("https://api.test/v2/items", config.url("/items"))
        assertEquals("https://api.test/v2/auth/login", config.identityUrl(IdentityPaths.LOGIN))
        assertEquals("https://api.test/items", AppConfig("https://api.test", apiPrefix = "").url("/items"))
        assertEquals("https://api.test/health/live", AppConfig("https://api.test/").healthUrl)
    }

    @Test
    fun a_path_without_its_slash_cannot_turn_into_another_host() {
        assertFailsWith<IllegalArgumentException> { AppConfig("https://api.test", apiPrefix = "api/v1") }
        assertFailsWith<IllegalArgumentException> { AppConfig("https://api.test", identityPath = "identity") }
    }

    @Test
    fun the_update_address_must_be_https() {
        assertEquals("https://example.test/app", AppConfig(updateUrl = "https://example.test/app").updateUrl)
        for (address in listOf("http://example.test/app", "market://details", "")) {
            assertFailsWith<IllegalArgumentException> { AppConfig(updateUrl = address) }
        }
    }

    @Test
    fun monitor_treats_gateway_errors_as_offline_and_other_answers_as_reachable() = runTest {
        var status = HttpStatusCode.OK
        val engine = MockEngine { respond("", status) }
        val monitor = ConnectivityMonitor(createHttpClient(engine, HttpClientOptions(maxRetries = 0)), "https://api.test/health")

        assertNull(monitor.online.value, "unknown before the first probe")
        assertTrue(monitor.check())
        assertEquals(true, monitor.online.value)

        status = HttpStatusCode.NotFound
        assertTrue(monitor.check())

        status = HttpStatusCode.BadGateway
        assertFalse(monitor.check())
        assertEquals(false, monitor.online.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun a_server_that_does_not_answer_is_reported_after_seconds() = runTest {
        val silent = MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { awaitCancellation() }
        }
        val monitor = ConnectivityMonitor(createHttpClient(MockEngine(silent)), "https://api.test/health")

        for ((quick, atMost) in listOf(false to 15_000L, true to 3_000L)) {
            val start = currentTime
            assertFalse(monitor.check(quick))
            assertTrue(currentTime - start in 1_000..atMost, "quick=$quick took ${currentTime - start} ms")
        }
    }
}
