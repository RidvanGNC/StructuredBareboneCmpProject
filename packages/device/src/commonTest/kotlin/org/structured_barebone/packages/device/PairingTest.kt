package org.structured_barebone.packages.device

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.SessionHeader
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.model.ProblemDetails
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.packages.device.data.DeviceCredentials
import org.structured_barebone.packages.device.data.DeviceErrorCodes
import org.structured_barebone.packages.device.data.DeviceRepository
import org.structured_barebone.packages.device.data.DeviceSessionMethod
import org.structured_barebone.packages.device.session.DeviceTexts
import org.structured_barebone.packages.device.viewmodel.PairingFields
import org.structured_barebone.packages.device.viewmodel.PairingViewModel
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.TextCodes
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rules of the pairing form and of the key it brings. */
@OptIn(ExperimentalCoroutinesApi::class)
class PairingTest {
    private val sent = mutableListOf<String>()
    private var refusal: Pair<HttpStatusCode, String>? = null
    private var release = CompletableDeferred(Unit)
    private var tokenRelease = CompletableDeferred(Unit)

    private val engine = MockEngine { request ->
        val path = request.url.encodedPath
        sent += path.substringAfterLast('/') + " " + request.body.toByteArray().decodeToString()
        release.await()
        if (path.endsWith("/token")) tokenRelease.await()
        val (status, body) = refusal ?: (HttpStatusCode.OK to if (path.endsWith("/token")) TOKEN else CREDENTIALS)
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
    }
    private val tokens = InMemoryTokenProvider()
    private val method = DeviceSessionMethod(AppConfig("https://api.test"))
    private val devices = DeviceRepository(createHttpClient(engine), AppConfig("https://api.test"), tokens, emptySet())

    private fun form(name: String = "Phone", code: String = "code") = PairingViewModel(name, devices).apply { editCode(code) }

    private fun PairingViewModel.fieldErrors() = state.value.errors.fields

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun a_form_the_server_would_refuse_is_not_sent() {
        assertEquals(mapOf(PairingFields.CODE to CodedText(TextCodes.FIELD_REQUIRED)), form(code = " \n").apply { pair() }.fieldErrors())
        assertEquals(mapOf(PairingFields.NAME to CodedText(TextCodes.FIELD_REQUIRED)), form(name = " ").apply { pair() }.fieldErrors())
        val long = form().apply { editName("x".repeat(101)) }
        assertEquals(mapOf(PairingFields.NAME to CodedText(DeviceTexts.NAME_LENGTH)), long.apply { pair() }.fieldErrors())
        assertTrue(sent.isEmpty())
    }

    @Test
    fun the_suggested_name_fits() = assertEquals(100, form(name = "x".repeat(300)).state.value.name.length)

    @Test
    fun a_code_is_sent_once_and_leaves_the_form() = runTest {
        release = CompletableDeferred()
        val model = form(name = " Phone ", code = " co\nde ")
        model.pair()
        model.pair()
        release.complete(Unit)

        val state = model.state.first { !it.submitting }
        assertEquals("", state.code)
        assertEquals(listOf("""register {"name":"Phone","pairingCode":"code"}"""), sent.toList())
        assertEquals("k1", DeviceCredentials.fromSecret(tokens.refreshToken()!!)!!.key)
    }

    /** The server shows it once, and the app can be closed at any moment after that. */
    @Test
    fun the_key_is_kept_before_anything_else_is_asked() = runTest {
        tokenRelease = CompletableDeferred()
        form().pair()

        withContext(Dispatchers.Default) { withTimeout(5_000) { tokens.sessionId.first { it != null } } }
        assertEquals("k1", DeviceCredentials.fromSecret(tokens.refreshToken()!!)!!.key)
    }

    @Test
    fun an_error_at_a_field_goes_with_the_next_edit() = runTest {
        refusal = HttpStatusCode.BadRequest to """{"status":400,"code":"devices.pairing_code.invalid"}"""
        val model = form()
        model.pair()
        model.state.first { !it.submitting }

        assertEquals(mapOf(PairingFields.CODE to CodedText(DeviceErrorCodes.INVALID_CODE)), model.fieldErrors())
        model.editCode("other")
        assertTrue(model.fieldErrors().isEmpty())
        assertNull(tokens.tokens())
    }

    @Test
    fun only_a_refused_key_ends_the_session() {
        for ((status, code) in listOf(401 to "auth.unauthenticated", 400 to "validation.failed", 401 to null, 500 to null)) {
            assertFalse(method.isRejection(ServerException(status, ProblemDetails(code = code))), code)
        }
        assertFalse(method.isRejection(ServerException(401, null)))
        assertTrue(method.isRejection(ServerException(401, ProblemDetails(code = DeviceErrorCodes.INVALID_KEY))))
    }

    /** Such as the tenant the user was removed from: the server refuses every request that names it. */
    @Test
    fun signing_out_sends_no_header_of_another_package() = runTest {
        val header = object : SessionHeader {
            override val name = "X-Workspace"
            override fun valueFor(sessionId: Long) = "a"
        }
        val seen = mutableMapOf<HttpMethod, String?>()
        val engine = MockEngine { request ->
            seen[request.method] = request.headers["X-Workspace"]
            respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val secret = DeviceCredentials("d1", "g1", "k1").toSecret()
        val options = HttpClientOptions(InMemoryTokenProvider("access", secret), "https://api.test", method, sessionHeaders = listOf(header))
        val client = createHttpClient(engine, options)

        client.get("https://api.test/api/v1/devices")
        method.revoke(client, secret)

        assertEquals(mapOf(HttpMethod.Get to "a", HttpMethod.Delete to null), seen.toMap())
    }

    @Test
    fun the_kept_secret_is_read_back_and_nothing_else_is_taken_for_one() {
        val device = DeviceCredentials.fromSecret(DeviceCredentials("d1", "g1", "k1").toSecret())!!
        assertEquals(listOf("d1", "g1", "k1"), listOf(device.deviceId, device.groupId, device.key))
        for (other in listOf("", "opaque", "0197a3c4", "{}", """{"deviceId":"d1"}""")) assertNull(DeviceCredentials.fromSecret(other), other)
    }

    @Test
    fun a_text_made_of_the_state_does_not_contain_the_code() =
        assertFalse("secret" in form(code = "secret").state.value.toString())

    private companion object {
        const val CREDENTIALS = """{"deviceId":"d1","groupId":"g1","key":"k1"}"""
        const val TOKEN = """{"accessToken":"access","expiresAt":"2030-01-01T00:00:00Z"}"""
    }
}
