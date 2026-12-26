package org.structured_barebone.data.contract

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.RevokeSessionStep
import org.structured_barebone.data.client.Versioned
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.implementation.AuthRepositoryImpl
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.fail

/**
 * Creates, changes and deletes a catalog item on a real backend. Skipped unless the environment names one; see
 * "Trying a running backend" in `contracts/README.md`. The account needs `catalog.items.read` and `catalog.items.write`.
 */
class RunningBackendTest {
    private val address = System.getenv("APP_TEST_API_BASE_URL").orEmpty()
    private val email = System.getenv("APP_TEST_EMAIL").orEmpty()
    private val password = System.getenv("APP_TEST_PASSWORD").orEmpty()

    private fun <T> Result<T>.orFail(what: String): T = when (this) {
        is Result.Success -> data
        is Result.Error -> fail("$what: $error")
    }

    private fun <T> Result<T>.error(): AppError = assertIs<Result.Error>(this).error

    @Test
    fun versions_and_idempotency_keys_work_on_the_real_backend() = runBlocking {
        assumeTrue("No running backend is configured", listOf(address, email, password).none { it.isBlank() })
        val config = AppConfig(address)
        val tokens = InMemoryTokenProvider()
        val client = createHttpClient(HttpClientOptions(tokens, address, AccountSessionMethod(config)))
        val items = CatalogItemRepository(client, config)
        AuthRepositoryImpl(client, config, tokens).login(email, password).orFail("sign-in")

        val new = NewCatalogItem("TEST-" + UUID.randomUUID().toString().take(8).uppercase(), "Client test", 10.0, "TRY")
        val key = UUID.randomUUID().toString()
        val created = items.create(new, key).orFail("create")
        var latest: Versioned<CatalogItem>? = created
        try {
            assertEquals(created, items.create(new, key).orFail("the same creation again"))

            val change = CatalogItemChange("Client test, changed", 12.5, "TRY")
            val seen = items.load(created.value.id).orFail("load")
            val updated = items.update(created.value.id, change, seen.version).orFail("update").also { latest = it }
            assertEquals(change.name, updated.value.name)

            assertEquals(ErrorKind.VERSION_CONFLICT, items.update(created.value.id, change, seen.version).error().kind)
            assertEquals(ErrorKind.VERSION_CONFLICT, items.delete(created.value.id, seen.version).error().kind)
            items.delete(created.value.id, updated.version).orFail("delete").also { latest = null }
            assertEquals(ErrorKind.NOT_FOUND, items.load(created.value.id).error().kind)
        } finally {
            latest?.let { items.delete(it.value.id, it.version) }
            RevokeSessionStep(client, AccountSessionMethod(config), tokens).run()
            client.close()
        }
    }
}
