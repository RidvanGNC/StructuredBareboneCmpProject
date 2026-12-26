package org.structured_barebone.packages.tenant.contract

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.contract.BackendContract
import org.structured_barebone.data.contract.ContractServer
import org.structured_barebone.packages.tenant.data.KtorTenantRepository
import org.structured_barebone.packages.tenant.model.PackageEntitlement
import org.structured_barebone.packages.tenant.model.TenantBootstrap
import org.structured_barebone.packages.tenant.model.TenantMembership
import org.structured_barebone.packages.tenant.model.TenantMode
import org.structured_barebone.packages.tenant.model.TenantRef
import org.structured_barebone.shared.model.Result
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The real client code of the package against `contracts/tenant-api.openapi.yaml` and against answers of the backend.
 * `docs/tenant-architecture.md` says how the contract is kept current.
 */
class TenantContractTest {
    private val config = AppConfig("https://api.test")
    private val text = contract("tenant-api.openapi.yaml")

    private fun contract(name: String) = File("../../contracts/$name").readText()

    /** The document with the parts it takes from the common contract. */
    private fun document(text: String): JsonObject {
        val own = ContractYaml(text).read()
        val common = ContractYaml(contract("common.openapi.yaml")).read().getValue("components").jsonObject
        val components = own.getValue("components").jsonObject
        val merged = (components.keys + common.keys).associateWith { kind ->
            JsonObject(common[kind]?.jsonObject.orEmpty() + components[kind]?.jsonObject.orEmpty())
        }
        return JsonObject(own + ("components" to JsonObject(merged)))
    }

    private fun runPackage(text: String): Pair<ContractServer, List<Result<TenantBootstrap>>> = runBlocking {
        val server = ContractServer(BackendContract(document(text).toString()))
        val engine = MockEngine { request -> with(server) { answer(request) } }
        val tenants = KtorTenantRepository(createHttpClient(engine, HttpClientOptions(maxRetries = 0)), config)
        server to listOf(tenants.loadBootstrap(), tenants.selectActiveTenant("t1"))
    }

    @Test
    fun every_request_and_answer_fits_the_contract() {
        val (server, answers) = runPackage(text)

        assertEquals(emptyList(), server.problems)
        assertEquals(setOf("GET /api/v1/client/tenant-bootstrap", "PUT /api/v1/client/tenant-context"), server.calls.toSet<String>())
        val sample = TenantRef("id", "displayName")
        val expected = TenantBootstrap(
            tenantMode = TenantMode.SINGLE_TENANT,
            subjectId = "subjectId",
            activeTenant = sample,
            memberships = listOf(TenantMembership(sample, listOf("roles"))),
            packageEntitlements = listOf(PackageEntitlement("packageId", "packageVersion", listOf("enabledFeatures"))),
            authorizationVersion = "authorizationVersion",
        )
        answers.forEach { assertEquals(expected, assertIs<Result.Success<TenantBootstrap>>(it).data) }
    }

    @Test
    fun the_models_have_exactly_the_fields_of_the_contract() {
        val schemas = document(text).getValue("components").jsonObject.getValue("schemas").jsonObject
        val models = mapOf<String, KSerializer<*>>(
            "TenantBootstrap" to TenantBootstrap.serializer(),
            "TenantRef" to TenantRef.serializer(),
            "TenantMembership" to TenantMembership.serializer(),
            "PackageEntitlement" to PackageEntitlement.serializer(),
        )
        for ((name, serializer) in models) {
            val schema = schemas.getValue(name).jsonObject
            val fields = serializer.descriptor.elementNames.toList()
            val required = fields.filterIndexed { index, _ -> !serializer.descriptor.isElementOptional(index) }
            assertEquals(schema.getValue("properties").jsonObject.keys, fields.toSet(), name)
            assertEquals(schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet(), required.toSet(), name)
        }
    }

    @Test
    fun a_renamed_field_or_address_is_noticed() {
        for (change in listOf("/api/v1/client" to "/v1/client", "tenantId" to "tenant", "subjectId" to "userId")) {
            val (server, answers) = runPackage(text.replace(change.first, change.second))
            assertTrue(server.problems.isNotEmpty() || answers.any { it is Result.Error }, "$change")
        }
    }

    /** Bodies the backend's own tests expect to the letter: without and with an active tenant. */
    @Test
    fun the_answers_of_the_backend_are_readable() = runBlocking {
        val none = """{"tenantMode":"MULTI_TENANT","subjectId":"ali","memberships":[],"packageEntitlements":[],"authorizationVersion":"none"}"""
        val one = """{"tenantMode":"MULTI_TENANT","subjectId":"ali","activeTenant":{"id":"t1","displayName":"Acme"},"memberships":[{"tenant":{"id":"t1","displayName":"Acme"},"roles":["editor","owner"]}],"packageEntitlements":[{"packageId":"catalog","packageVersion":"1.2.0","enabledFeatures":["export","images"]}],"authorizationVersion":"v"}"""
        val read = listOf(none, one).map { body ->
            val engine = MockEngine { respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }
            assertIs<Result.Success<TenantBootstrap>>(KtorTenantRepository(createHttpClient(engine), config).loadBootstrap()).data
        }

        assertEquals(TenantBootstrap(TenantMode.MULTI_TENANT, "ali", null, emptyList(), emptyList(), "none"), read[0])
        assertEquals(TenantRef("t1", "Acme"), read[1].activeTenant)
        assertEquals(listOf(PackageEntitlement("catalog", "1.2.0", listOf("export", "images"))), read[1].packageEntitlements)
    }

    /** The backend generates its document with the tenancy module off. Once it lists the addresses, check against it. */
    @Test
    fun the_copy_of_the_backend_document_does_not_describe_tenants_yet() {
        assertFalse("/client/tenant-" in contract("backend/v1.json"), "Compare with contracts/backend/v1.json and drop tenant-api.openapi.yaml")
    }
}
