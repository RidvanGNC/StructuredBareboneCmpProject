package org.structured_barebone.packages.tenant

import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.RevokeSessionStep
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.implementation.AuthRepositoryImpl
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.packages.tenant.data.KtorTenantRepository
import org.structured_barebone.packages.tenant.runtime.OpenTenant
import org.structured_barebone.packages.tenant.runtime.TenantHeader
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.fail

/**
 * What the package relies on, asked of a real backend with its tenancy module on, and of [FakeTenantBackend], so that the
 * fake stays honest. The real one is skipped unless the environment names it; see `docs/tenant-architecture.md`.
 */
class RunningTenantBackendTest {
    private fun <T> Result<T>.orFail(what: String): T = when (this) {
        is Result.Success -> data
        is Result.Error -> fail("$what: $error")
    }

    private fun check(address: String, email: String, password: String) = runBlocking {
        val config = AppConfig(address)
        val tokens = InMemoryTokenProvider()
        val header = TenantHeader()
        val method = AccountSessionMethod(config)
        val client = createHttpClient(HttpClientOptions(tokens, address, method, sessionHeaders = listOf(header)))
        val tenants = KtorTenantRepository(client, config)
        suspend fun catalog() = client.get(config.url("/catalog/items")).status
        AuthRepositoryImpl(client, config, tokens).login(email, password).orFail("sign-in")
        try {
            val tenant = tenants.loadBootstrap().orFail("bootstrap").memberships.first().tenant
            assertEquals(tenant, tenants.selectActiveTenant(tenant.id).orFail("select").activeTenant)
            assertEquals(tenant, tenants.loadBootstrap().orFail("bootstrap").activeTenant)
            assertEquals(403, assertFailsWith<ServerException>("without the header") { catalog() }.status)

            header.open(OpenTenant(tokens.sessionId.value!!, tenant.id))
            assertEquals(HttpStatusCode.OK, catalog())

            val foreign = UUID.randomUUID().toString()
            assertEquals(ErrorKind.FORBIDDEN, assertIs<Result.Error>(tenants.selectActiveTenant(foreign)).error.kind)
            header.open(OpenTenant(tokens.sessionId.value!!, foreign))
            assertEquals(403, assertFailsWith<ServerException>("with a foreign tenant") { catalog() }.status)
            assertEquals(tenant, tenants.loadBootstrap().orFail("bootstrap with a stale choice").activeTenant)
        } finally {
            header.open(null)
            RevokeSessionStep(client, method, tokens).run()
            client.close()
        }
    }

    @Test
    fun the_fake_backend_behaves_as_expected() = FakeTenantBackend().use { backend ->
        backend.memberships["ada"] = listOf(FakeTenantBackend.ACME, FakeTenantBackend.GLOBEX)
        check(backend.address, "ada@example.test", "secret")
    }

    @Test
    fun a_running_backend_behaves_the_same() {
        val (address, email, password) = listOf("APP_TEST_API_BASE_URL", "APP_TEST_EMAIL", "APP_TEST_PASSWORD").map { System.getenv(it).orEmpty() }
        val configured = System.getenv("APP_TEST_TENANCY") == "true" && listOf(address, email, password).none { it.isBlank() }
        assumeTrue("No running backend with tenants is configured", configured)
        check(address, email, password)
    }
}
