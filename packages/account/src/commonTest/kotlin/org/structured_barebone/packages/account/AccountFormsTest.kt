package org.structured_barebone.packages.account

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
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
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.packages.account.data.AccountRepository
import org.structured_barebone.packages.account.session.AccountTexts
import org.structured_barebone.packages.account.viewmodel.ConfirmEmailViewModel
import org.structured_barebone.packages.account.viewmodel.Fields
import org.structured_barebone.packages.account.viewmodel.RegisterViewModel
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.TextCodes
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The rules every account form shares, shown with the smallest ones. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountFormsTest {
    private val sent = mutableListOf<String>()
    private var status = HttpStatusCode.Accepted
    private var answer = """{"message":"Text of the server"}"""
    private var release = CompletableDeferred(Unit)

    private val engine = MockEngine { request ->
        sent += request.body.toByteArray().decodeToString()
        release.await()
        respond(answer, status, headersOf(HttpHeaders.ContentType, "application/json"))
    }
    private val accounts = AccountRepository(createHttpClient(engine), AppConfig("https://api.test"))

    private fun refuse(body: String) {
        status = HttpStatusCode.BadRequest
        answer = body
    }

    private fun registration(password: String) =
        RegisterViewModel(" new@example.test ", accounts).apply { edit(Fields.PASSWORD, password) }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun a_password_of_the_wrong_length_is_refused_without_a_request() = runTest {
        for (length in listOf(11, 129)) {
            val model = registration("x".repeat(length))
            model.submit()
            assertEquals(mapOf(Fields.PASSWORD to CodedText(AccountTexts.PASSWORD_LENGTH)), model.state.value.errors.fields)
        }
        assertTrue(sent.isEmpty())

        for (length in listOf(12, 128)) {
            val model = registration("x".repeat(length))
            model.submit()
            model.state.first { it.done }
        }
        assertEquals(2, sent.size)
    }

    @Test
    fun an_empty_field_is_required() = runTest {
        val model = registration("")

        model.submit()

        assertEquals(mapOf(Fields.PASSWORD to CodedText(TextCodes.FIELD_REQUIRED)), model.state.value.errors.fields)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun an_accepted_form_forgets_the_password() = runTest {
        val model = registration("long enough password")

        model.submit()
        val state = model.state.first { it.done }

        assertEquals(listOf("""{"email":"new@example.test","password":"long enough password"}"""), sent)
        assertEquals("", state[Fields.PASSWORD])
        assertEquals(" new@example.test ", state[Fields.EMAIL])
    }

    @Test
    fun a_second_press_sends_nothing_more() = runTest {
        release = CompletableDeferred()
        val model = registration("long enough password")

        model.submit()
        model.submit()
        release.complete(Unit)
        model.state.first { it.done }
        model.submit()

        assertEquals(1, sent.size)
    }

    /** The next page names this address and sends new messages to it. */
    @Test
    fun an_accepted_form_keeps_the_address_that_was_sent() = runTest {
        release = CompletableDeferred()
        val model = registration("long enough password")

        model.submit()
        model.edit(Fields.EMAIL, "other@example.test")
        release.complete(Unit)

        assertEquals(" new@example.test ", model.state.first { it.done }[Fields.EMAIL])
    }

    @Test
    fun the_reason_of_the_server_stands_at_its_field_until_it_is_edited() = runTest {
        refuse("""{"status":400,"code":"auth.email.disposable","errors":{"email":["Text of the server"]}}""")
        val model = registration("long enough password")

        model.submit()
        val refused = model.state.first { it.errors.fields.isNotEmpty() }

        assertEquals(mapOf(Fields.EMAIL to CodedText("auth.email.disposable")), refused.errors.fields)
        assertEquals("long enough password", refused[Fields.PASSWORD])
        model.edit(Fields.EMAIL, "other@example.test")
        assertTrue(model.state.value.errors.fields.isEmpty())
    }

    @Test
    fun an_error_without_a_field_of_the_form_is_a_general_one() = runTest {
        refuse("""{"status":400,"code":"validation.failed","errors":{"userId":["Text of the server"]}}""")
        val model = ConfirmEmailViewModel("new@example.test", accounts, AppMessages())
        model.edit(Fields.TOKEN, "0197a3c4-5b6d-7e8f-9a0b-1c2d3e4f5a6b " + "t".repeat(43))

        model.submit()

        assertEquals(ErrorKind.VALIDATION, model.state.first { it.errors.general != null }.errors.general?.kind)
    }
}
