package org.structured_barebone.packages.tenant.runtime

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.util.AttributeKey
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.structured_barebone.data.client.SessionHeader

/** The tenant whose pages are on the screen, and the session they belong to. */
data class OpenTenant(val sessionId: Long, val tenantId: String)

/**
 * Names the open tenant in every request of its session, except in those marked with [withoutTenant]. The id only
 * selects: the server checks the membership each time. While no tenant is open there is no header, and the server
 * refuses what belongs to a tenant.
 */
class TenantHeader : SessionHeader {
    private val mutableOpen = MutableStateFlow<OpenTenant?>(null)
    val open: StateFlow<OpenTenant?> = mutableOpen.asStateFlow()

    private val mutableForbidden = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The tenant of every request that was answered with 403. */
    val forbidden: SharedFlow<String> = mutableForbidden.asSharedFlow()

    override val name: String = "X-Tenant-Id"

    override fun valueFor(request: HttpRequestBuilder, sessionId: Long): String? =
        open.value?.takeIf { it.sessionId == sessionId && WithoutTenantKey !in request.attributes }?.tenantId

    override fun onForbidden(value: String) {
        mutableForbidden.tryEmit(value)
    }

    internal fun open(tenant: OpenTenant?) {
        mutableOpen.value = tenant
    }
}

private val WithoutTenantKey = AttributeKey<Unit>("WithoutTenant")

/** For the requests that find out about the tenants; they must not depend on the one that is open. */
internal fun HttpRequestBuilder.withoutTenant() = attributes.put(WithoutTenantKey, Unit)
