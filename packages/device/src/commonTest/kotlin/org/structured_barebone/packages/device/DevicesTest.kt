package org.structured_barebone.packages.device

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.packages.device.data.DeviceRepository
import org.structured_barebone.packages.device.viewmodel.DevicesViewModel
import org.structured_barebone.shared.model.AppMessages
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The list of devices while its requests overtake each other. */
@OptIn(ExperimentalCoroutinesApi::class)
class DevicesTest {
    private class Request(val method: HttpMethod) {
        val answer = CompletableDeferred<Pair<HttpStatusCode, String>>()

        fun answer(body: String, status: HttpStatusCode = HttpStatusCode.OK) = answer.complete(status to body)
    }

    /** Every request waits here until the test answers it. */
    private val requests = Channel<Request>(Channel.UNLIMITED)
    private val engine = MockEngine { data ->
        val (status, body) = Request(data.method).also { requests.send(it) }.answer.await()
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
    }
    private val config = AppConfig("https://api.test")
    private val tokens = InMemoryTokenProvider("access", "secret")
    private val messages = AppMessages()
    private val devices = DeviceRepository(createHttpClient(engine), config, tokens, emptySet())

    private fun names(model: DevicesViewModel) = model.state.value.devices?.map { it.name }

    private suspend fun assertNever(event: suspend () -> Any?) =
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(300) { event() } })

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_answer_to_the_last_request_counts() = runTest {
        val model = DevicesViewModel(devices, messages)
        val first = requests.receive()
        model.load()
        requests.receive().answer(list(seen = "null"))
        model.state.first { it.devices != null }

        first.answer("{}", HttpStatusCode.InternalServerError)

        assertNever { model.state.first { it.error != null } }
    }

    /** The end of the session has its own message, which goes with the next pairing. One of this page would stay. */
    @Test
    fun a_refused_key_ends_the_session_without_a_message_of_the_page() = runTest {
        val model = DevicesViewModel(devices, messages)
        requests.receive()
        model.createCode()
        requests.receive().answer("""{"status":401,"code":"devices.invalid_key"}""", HttpStatusCode.Unauthorized)

        tokens.sessionId.first { it == null }
        assertNever { messages.current.first { it != null } }
    }

    @Test
    fun a_removed_device_does_not_come_back_with_a_list_from_before() = runTest {
        val model = DevicesViewModel(devices, messages)
        requests.receive().answer(list(seen = "null"))
        val old = model.state.first { it.devices != null }.devices!!.single { !it.isCurrent }

        model.remove(old)
        val removal = requests.receive()
        assertEquals(HttpMethod.Delete, removal.method)
        model.load()
        val before = requests.receive()
        removal.answer("", HttpStatusCode.NoContent)
        val after = requests.receive()
        before.answer(list(seen = "null"))
        after.answer("[$OWN]")

        model.state.first { it.devices != null }
        assertEquals(listOf("Own"), names(model))
    }

    /** It can have asked for an access token since the list was loaded. */
    @Test
    fun a_removed_device_leaves_a_newer_list() = runTest {
        val model = DevicesViewModel(devices, messages)
        requests.receive().answer(list(seen = "null"))
        val old = model.state.first { it.devices != null }.devices!!.single { !it.isCurrent }

        model.remove(old)
        val removal = requests.receive()
        model.load()
        requests.receive().answer(list(seen = "\"2026-03-09T12:00:00Z\""))
        model.state.first { it.devices != null }
        removal.answer("", HttpStatusCode.NoContent)

        model.state.first { it.devices?.size == 1 }
        assertEquals(listOf("Own"), names(model))
    }

    private companion object {
        const val OWN = """{"id":"d1","name":"Own","registeredAt":"2026-03-01T12:00:00Z","lastSeenAt":null,"isCurrent":true}"""

        fun list(seen: String) =
            """[$OWN,{"id":"d2","name":"Old","registeredAt":"2026-03-01T12:00:00Z","lastSeenAt":$seen,"isCurrent":false}]"""
    }
}
