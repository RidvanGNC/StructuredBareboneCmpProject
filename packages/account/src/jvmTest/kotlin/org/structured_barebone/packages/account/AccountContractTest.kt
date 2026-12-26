package org.structured_barebone.packages.account

import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.runBlocking
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.contract.BackendContract
import org.structured_barebone.data.contract.ContractServer
import org.structured_barebone.packages.account.data.AccountPaths
import org.structured_barebone.packages.account.data.AccountRepository
import org.structured_barebone.packages.account.data.AccountSession
import org.structured_barebone.packages.account.data.MailedCode
import org.structured_barebone.shared.model.Result
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Every call of the package against the copy of the backend's contract, like `BackendContractTest` in `:data`. */
class AccountContractTest {
    private val text = File("../../contracts/backend/v1.json").readText()

    /** Calls everything that exists on the backend. */
    private fun run(contract: BackendContract): ContractServer = runBlocking {
        val server = ContractServer(contract)
        val engine = MockEngine { request -> with(server) { answer(request) } }
        val accounts = AccountRepository(createHttpClient(engine, HttpClientOptions(maxRetries = 0)), AppConfig("https://api.test"))
        val code = MailedCode("0197a3c4-5b6d-7e8f-9a0b-1c2d3e4f5a6b", "token")
        val answers = mapOf(
            "register" to accounts.register("user@example.test", "password"),
            "confirm" to accounts.confirmEmail(code),
            "resend" to accounts.resendConfirmation("user@example.test"),
            "forgot" to accounts.forgotPassword("user@example.test"),
            "reset" to accounts.resetPassword(code, "password"),
            "change" to accounts.changePassword("old", "new"),
            "sessions" to accounts.sessions(),
            "end session" to accounts.endSession("0197a3c4-5b6d-7e8f-9a0b-1c2d3e4f5a6b"),
        )
        for ((name, answer) in answers) if (answer is Result.Error) server.problems += "the answer to '$name' is not readable"
        server
    }

    private fun sessionProblems(contract: BackendContract): List<String> =
        contract.operation("GET", "/api/v1/identity" + AccountPaths.SESSIONS)!!
            .problemsWithResponse(200, AccountSession.serializer().descriptor)

    @Test
    fun every_request_is_in_the_contract() = assertEquals(emptyList(), run(BackendContract(text)).problems)

    @Test
    fun every_address_is_exercised_here() {
        val known = AccountPaths::class.java.declaredFields
            .filter { it.type == String::class.java }
            .map { "/api/v1/identity" + it.get(null) }

        val called = run(BackendContract(text)).calls.map { it.substringAfter(' ').substringBefore("/0197a3c4") }

        assertEquals(known.toSet(), called.toSet() + ("/api/v1/identity" + AccountPaths.DELETE_ACCOUNT))
    }

    @Test
    fun every_field_of_a_session_is_in_the_contract() {
        // The client is ready to mark the own session. Remove this when the copy has the field.
        assertEquals(listOf("reads the unknown field 'current' of 200"), sessionProblems(BackendContract(text)))
    }

    /** When this fails, the backend has the endpoint: compare it with `AccountRepository.deleteAccount` and add it above. */
    @Test
    fun the_backend_cannot_delete_an_account_yet() =
        assertNull(BackendContract(text).operation("POST", "/api/v1/identity" + AccountPaths.DELETE_ACCOUNT))

    @Test
    fun a_renamed_field_is_noticed() {
        for (field in listOf("email", "password", "userId", "token", "newPassword", "currentPassword")) {
            assertTrue(run(BackendContract(text.replace("\"$field\"", "\"renamed\""))).problems.isNotEmpty(), field)
        }
        for (field in listOf("id", "lastActiveAt", "expiresAt")) {
            val problems = sessionProblems(BackendContract(text.replace("\"$field\"", "\"renamed\"")))
            assertTrue(problems.any { "'$field'" in it }, "$field: $problems")
        }
    }
}
