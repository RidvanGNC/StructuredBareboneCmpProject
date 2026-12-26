package org.structured_barebone.data.contract

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.IdentityPaths
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.RevokeSessionStep
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.implementation.AuthRepositoryImpl
import org.structured_barebone.data.model.ProblemDetails
import org.structured_barebone.data.model.TokenPair
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.Result
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The client works against the backend without a code change only while its addresses, methods and fields are those of
 * the backend's contract. The real client code runs here against a server built from the copy of that contract.
 */
class BackendContractTest {
    private val text = File("../contracts/backend/v1.json").readText()
    private val config = AppConfig("https://api.test")

    private class Recording(val calls: Set<String>, val problems: List<String>, val profile: Result<UserProfile>)

    /** Signs in, reads the profile with an expired token (so it is refreshed) and signs out. */
    private fun runClient(contract: BackendContract): Recording = runBlocking {
        val calls = linkedSetOf<String>()
        val problems = mutableListOf<String>()
        var expired = true
        val engine = MockEngine { request ->
            val call = "${request.method.value} ${request.url.encodedPath}"
            calls += call
            val operation = contract.operation(request.method.value, request.url.encodedPath)
            if (operation == null) {
                problems += "$call is not in the contract"
                return@MockEngine respond("", HttpStatusCode.NotFound)
            }
            problems += operation.problemsWithRequest(request.body.toByteArray().decodeToString()).map { "$call $it" }
            if (call.endsWith(IdentityPaths.ME) && expired) {
                expired = false
                return@MockEngine respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            }
            val status = operation.successStatus()
            respond(operation.sampleResponse(status), HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val tokens = InMemoryTokenProvider()
        val options = HttpClientOptions(tokens, config.apiBaseUrl, AccountSessionMethod(config), maxRetries = 0)
        val client = createHttpClient(engine, options)
        val repository = AuthRepositoryImpl(client, config, tokens)

        if (repository.login("user@example.test", "secret") is Result.Error) problems += "the sign-in answer is not readable"
        val profile = repository.profile()
        RevokeSessionStep(client, AccountSessionMethod(config), tokens).run()
        Recording(calls, problems, profile)
    }

    @Test
    fun every_request_of_the_client_is_in_the_contract() {
        val run = runClient(BackendContract(text))

        assertEquals(emptyList(), run.problems)
        assertEquals("email", assertIs<Result.Success<UserProfile>>(run.profile).data.email)
    }

    @Test
    fun every_identity_address_the_client_knows_is_exercised_here() {
        val known = IdentityPaths::class.java.declaredFields
            .filter { it.type == String::class.java }
            .map { "/api/v1/identity" + it.get(null) }

        assertTrue(known.isNotEmpty())
        assertEquals(known.toSet(), runClient(BackendContract(text)).calls.map { it.substringAfter(' ') }.toSet())
    }

    @Test
    fun every_response_field_the_client_reads_is_in_the_contract() {
        assertEquals(listOf(DISPLAY_NAME_GAP), responseProblems(BackendContract(text)))
    }

    @Test
    fun a_renamed_field_or_address_is_noticed() {
        assertTrue(runClient(BackendContract(text.replace("\"password\"", "\"secret\""))).problems.isNotEmpty())
        assertTrue(runClient(BackendContract(text.replace("/identity/me\"", "/identity/profile\""))).problems.isNotEmpty())
        for (field in listOf("accessToken", "refreshToken", "email", "emailConfirmed", "roles", "permissions", "code", "traceId")) {
            val problems = responseProblems(BackendContract(text.replace("\"$field\"", "\"renamed\"")))
            assertTrue(problems.any { "'$field'" in it }, "$field: $problems")
        }
    }

    private fun responseProblems(contract: BackendContract): List<String> {
        val read = listOf(
            Triple("POST", IdentityPaths.LOGIN, 200) to TokenPair.serializer().descriptor,
            Triple("POST", IdentityPaths.REFRESH, 200) to TokenPair.serializer().descriptor,
            Triple("GET", IdentityPaths.ME, 200) to UserProfile.serializer().descriptor,
            Triple("POST", IdentityPaths.LOGIN, 400) to ProblemDetails.serializer().descriptor,
        )
        return read.flatMap { (response, descriptor) ->
            val (method, path, status) = response
            val operation = contract.operation(method, "/api/v1/identity$path") ?: return@flatMap listOf("$path is missing")
            operation.problemsWithResponse(status, descriptor).map { "$path $it" }
        }
    }

    private companion object {
        /** The backend has no display name yet and the client treats it as optional. Remove this when the copy has it. */
        const val DISPLAY_NAME_GAP = "/me reads the unknown field 'displayName' of 200"
    }
}
