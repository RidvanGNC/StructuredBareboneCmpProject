package org.structured_barebone.packages.tenant.runtime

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
 * Names the open tenant in every request of its session, except in those marked with `withoutSessionHeaders()`. The
 * id only selects: the server checks the membership each time. While no tenant is open there is no header, and the server
 * refuses what belongs to a tenant.
 */
class TenantHeader : SessionHeader {
    private val mutableOpen = MutableStateFlow<OpenTenant?>(null)
    val open: StateFlow<OpenTenant?> = mutableOpen.asStateFlow()

    private val mutableForbidden = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The tenant of every request that was answered with 403. */
    val forbidden: SharedFlow<String> = mutableForbidden.asSharedFlow()

    override val name: String = "X-Tenant-Id"

    override fun valueFor(sessionId: Long): String? = open.value?.takeIf { it.sessionId == sessionId }?.tenantId

    override fun onForbidden(value: String) {
        mutableForbidden.tryEmit(value)
    }

    internal fun open(tenant: OpenTenant?) {
        mutableOpen.value = tenant
    }
}
