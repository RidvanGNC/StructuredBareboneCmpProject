package org.structured_barebone.packages.tenant.data

import org.structured_barebone.packages.tenant.model.TenantBootstrap
import org.structured_barebone.shared.model.Result

interface TenantRepository {
    suspend fun loadBootstrap(): Result<TenantBootstrap>

    /** The server verifies membership and returns the complete refreshed authorization state. */
    suspend fun selectActiveTenant(tenantId: String): Result<TenantBootstrap>
}
