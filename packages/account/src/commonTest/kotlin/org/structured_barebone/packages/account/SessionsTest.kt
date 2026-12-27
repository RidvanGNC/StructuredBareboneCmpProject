package org.structured_barebone.packages.account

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
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.packages.account.data.AccountRepository
import org.structured_barebone.packages.account.viewmodel.SessionsViewModel
import org.structured_barebone.shared.model.AppMessages
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The list of sessions while its requests overtake each other. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionsTest {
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
    private val accounts = AccountRepository(createHttpClient(engine), AppConfig("https://api.test"))

    private fun ids(model: SessionsViewModel) = model.state.value.sessions?.map { it.id }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_answer_to_the_last_request_counts() = runTest {
        val model = SessionsViewModel(accounts, AppMessages())
        val first = requests.receive()
        model.load()
        requests.receive().answer(list("s1", "s2"))
        model.state.first { it.sessions != null }

        first.answer("{}", HttpStatusCode.InternalServerError)

        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(300) { model.state.first { it.error != null } } })
    }

    @Test
    fun an_ended_session_does_not_come_back_with_a_list_from_before() = runTest {
        val model = SessionsViewModel(accounts, AppMessages())
        requests.receive().answer(list("s1", "s2"))
        val other = model.state.first { it.sessions != null }.sessions!!.last()

        model.end(other)
        val end = requests.receive()
        assertEquals(HttpMethod.Delete, end.method)
        model.load()
        val before = requests.receive()
        end.answer("", HttpStatusCode.NoContent)
        val after = withContext(Dispatchers.Default) { withTimeoutOrNull(2_000) { requests.receive() } }
        before.answer(list("s1", "s2"))
        after?.answer(list("s1"))

        model.state.first { it.sessions != null }
        assertEquals(listOf("s1"), ids(model))
    }

    /** It can have been used since the list was loaded. */
    @Test
    fun an_ended_session_leaves_a_newer_list() = runTest {
        val model = SessionsViewModel(accounts, AppMessages())
        requests.receive().answer(list("s1", "s2"))
        val other = model.state.first { it.sessions != null }.sessions!!.last()

        model.end(other)
        val end = requests.receive()
        model.load()
        requests.receive().answer(list("s1", "s2", activeAt = "2026-03-09T13:00:00Z"))
        model.state.first { it.sessions != null }
        end.answer("", HttpStatusCode.NoContent)

        withContext(Dispatchers.Default) { withTimeoutOrNull(2_000) { model.state.first { it.sessions?.size == 1 } } }
        assertEquals(listOf("s1"), ids(model))
    }

    private fun list(vararg ids: String, activeAt: String = "2026-03-09T12:00:00Z") =
        ids.joinToString(",", "[", "]") { """{"id":"$it","lastActiveAt":"$activeAt","expiresAt":"2026-04-09T12:00:00Z"}""" }
}
