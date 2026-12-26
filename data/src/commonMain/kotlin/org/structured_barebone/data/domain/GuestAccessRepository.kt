package org.structured_barebone.data.domain

import org.structured_barebone.data.model.GuestSetting
import org.structured_barebone.shared.model.Result

/** Where the guest setting comes from. Read it from `GuestAccess`, which keeps it. */
fun interface GuestAccessRepository {
    suspend fun setting(): Result<GuestSetting>
}
