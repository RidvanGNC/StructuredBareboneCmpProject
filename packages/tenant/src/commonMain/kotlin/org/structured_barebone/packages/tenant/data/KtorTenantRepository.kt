package org.structured_barebone.packages.tenant.data

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.withoutSessionHeaders
import org.structured_barebone.data.implementation.BaseRepository
import org.structured_barebone.packages.tenant.model.TenantBootstrap
import org.structured_barebone.shared.model.Result

/**
 * These requests find out about the tenants, so they must not depend on the one that is open.
 *
 * @param httpClient the client of the app, which sends the token of the session.
 */
class KtorTenantRepository(
    private val httpClient: HttpClient,
    private val config: AppConfig,
) : BaseRepository(), TenantRepository {
    override suspend fun loadBootstrap(): Result<TenantBootstrap> = safeCall {
        httpClient.get(config.url("/client/tenant-bootstrap")) { withoutSessionHeaders() }.body<TenantBootstrap>()
    }

    override suspend fun selectActiveTenant(tenantId: String): Result<TenantBootstrap> = safeCall {
        httpClient.put(config.url("/client/tenant-context")) {
            withoutSessionHeaders()
            contentType(ContentType.Application.Json)
            setBody(SelectActiveTenantRequest(tenantId))
        }.body<TenantBootstrap>()
    }
}

@Serializable
private data class SelectActiveTenantRequest(val tenantId: String)
