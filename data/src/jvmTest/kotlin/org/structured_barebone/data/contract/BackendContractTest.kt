package org.structured_barebone.data.contract

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headers
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.IdempotentCreation
import org.structured_barebone.data.client.IdentityPaths
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.RecordVersion
import org.structured_barebone.data.client.RevokeSessionStep
import org.structured_barebone.data.client.Versioned
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.implementation.AuthRepositoryImpl
import org.structured_barebone.data.model.ProblemDetails
import org.structured_barebone.data.model.TokenPair
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.ErrorKind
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

    /** A server that answers as the contract says and writes down every request that does not fit it. */
    private class ContractServer(private val contract: BackendContract) {
        val calls = linkedSetOf<String>()
        val problems = mutableListOf<String>()

        suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
            val call = "${request.method.value} ${request.url.encodedPath}"
            calls += call
            val operation = contract.operation(request.method.value, request.url.encodedPath)
            if (operation == null) {
                problems += "$call is not in the contract"
                return respond("", HttpStatusCode.NotFound)
            }
            problems += operation.problemsWithRequest(request.body.toByteArray().decodeToString()).map { "$call $it" }
            problems += operation.problemsWithHeaders(request.headers.names()).map { "$call $it" }
            val status = operation.successStatus()
            val headers = headers {
                append(HttpHeaders.ContentType, "application/json")
                if (HttpHeaders.ETag in operation.responseHeaders(status)) append(HttpHeaders.ETag, "\"1\"")
            }
            return respond(operation.sampleResponse(status), HttpStatusCode.fromValue(status), headers)
        }
    }

    /** Signs in, reads the profile with an expired token (so it is refreshed) and signs out. */
    private fun runClient(contract: BackendContract): Recording = runBlocking {
        val server = ContractServer(contract)
        var expired = true
        val engine = MockEngine { request ->
            val answer = with(server) { answer(request) }
            if (request.url.encodedPath.endsWith(IdentityPaths.ME) && expired) {
                expired = false
                return@MockEngine respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            }
            answer
        }
        val tokens = InMemoryTokenProvider()
        val options = HttpClientOptions(tokens, config.apiBaseUrl, AccountSessionMethod(config), maxRetries = 0)
        val client = createHttpClient(engine, options)
        val repository = AuthRepositoryImpl(client, config, tokens)

        if (repository.login("user@example.test", "secret") is Result.Error) server.problems += "the sign-in answer is not readable"
        val profile = repository.profile()
        RevokeSessionStep(client, AccountSessionMethod(config), tokens).run()
        Recording(server.calls, server.problems, profile)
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

    /** Creates, reads, changes and deletes a record the way `data/README.md` describes. */
    private fun runCatalog(contract: BackendContract): ContractServer = runBlocking {
        val server = ContractServer(contract)
        val engine = MockEngine { request -> with(server) { answer(request) } }
        val items = CatalogItemRepository(createHttpClient(engine, HttpClientOptions(maxRetries = 0)), config)

        val created = IdempotentCreation().run(NewCatalogItem("SKU-1", "Lamp", 10.0, "TRY")) { key ->
            items.create(NewCatalogItem("SKU-1", "Lamp", 10.0, "TRY"), key)
        }
        val loaded = items.load("1")
        val updated = items.update("1", CatalogItemChange("Desk lamp", 12.5, "TRY"), RecordVersion("\"1\""))
        val deleted = items.delete("1", RecordVersion("\"1\""))
        for ((name, result) in mapOf("create" to created, "load" to loaded, "update" to updated, "delete" to deleted)) {
            if (result is Result.Error) server.problems += "the answer to '$name' is not readable"
        }
        server
    }

    @Test
    fun versioned_and_idempotent_requests_are_in_the_contract() {
        val server = runCatalog(BackendContract(text))

        assertEquals(emptyList(), server.problems)
        assertEquals(setOf("POST", "GET", "PUT", "DELETE"), server.calls.map { it.substringBefore(' ') }.toSet())
    }

    @Test
    fun a_missing_or_renamed_header_is_noticed() {
        for (header in listOf("\"If-Match\"", "\"Idempotency-Key\"", "\"ETag\"")) {
            assertTrue(runCatalog(BackendContract(text.replace(header, "\"X-Other\""))).problems.isNotEmpty(), header)
        }
    }

    @Test
    fun a_stale_version_is_a_conflict_and_the_current_record_can_be_changed() = runBlocking {
        var version = 3
        val item = BackendContract(text).operation("GET", "/api/v1/catalog/items/1")!!.sampleResponse(200)
        val engine = MockEngine { request ->
            val problem = when (request.headers[HttpHeaders.IfMatch]) {
                "\"$version\"" -> null.also { version++ }
                null -> if (request.method == HttpMethod.Get) null else 428 to "request.precondition_required"
                else -> 412 to "catalog.item.version_mismatch"
            }
            if (problem == null) respond(item, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.ETag to listOf("\"$version\"")))
            else respond("""{"status":${problem.first},"code":"${problem.second}"}""", HttpStatusCode.fromValue(problem.first))
        }
        val items = CatalogItemRepository(createHttpClient(engine), config)
        val change = CatalogItemChange("Desk lamp", 12.5, "TRY")
        val seen = assertIs<Result.Success<Versioned<CatalogItem>>>(items.load("1")).data
        version++ // Someone else was faster.

        for (refused in listOf(items.update("1", change, seen.version), items.delete("1", seen.version))) {
            val error = assertIs<Result.Error>(refused).error
            assertEquals(ErrorKind.VERSION_CONFLICT, error.kind)
            assertEquals("catalog.item.version_mismatch", error.code)
        }

        val current = assertIs<Result.Success<Versioned<CatalogItem>>>(items.load("1")).data
        val saved = assertIs<Result.Success<Versioned<CatalogItem>>>(items.update("1", change, current.version)).data
        assertIs<Result.Success<Unit>>(items.delete("1", saved.version))
        Unit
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
            Triple("POST", "/identity" + IdentityPaths.LOGIN, 200) to TokenPair.serializer().descriptor,
            Triple("POST", "/identity" + IdentityPaths.REFRESH, 200) to TokenPair.serializer().descriptor,
            Triple("GET", "/identity" + IdentityPaths.ME, 200) to UserProfile.serializer().descriptor,
            Triple("POST", "/identity" + IdentityPaths.LOGIN, 400) to ProblemDetails.serializer().descriptor,
            Triple("GET", "/catalog/items/1", 200) to CatalogItem.serializer().descriptor,
        )
        return read.flatMap { (response, descriptor) ->
            val (method, path, status) = response
            val operation = contract.operation(method, "/api/v1$path") ?: return@flatMap listOf("$path is missing")
            operation.problemsWithResponse(status, descriptor).map { "$path $it" }
        }
    }

    private companion object {
        /** The backend has no display name yet and the client treats it as optional. Remove this when the copy has it. */
        const val DISPLAY_NAME_GAP = "/identity/me reads the unknown field 'displayName' of 200"
    }
}
