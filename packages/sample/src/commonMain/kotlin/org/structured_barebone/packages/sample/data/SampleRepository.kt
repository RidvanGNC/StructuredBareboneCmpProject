package org.structured_barebone.packages.sample.data

import org.structured_barebone.shared.model.Page
import org.structured_barebone.shared.model.Result

internal interface SampleRepository {
    suspend fun status(): Result<String>

    /** One page of the fixture records, paged by cursor like the backend's list endpoints. */
    suspend fun records(query: SampleRecordQuery, cursor: String?): Result<Page<SampleRecord>>

    /** One fixture record; `NOT_FOUND` when there is none with this id. */
    suspend fun record(id: Int): Result<SampleRecord>
}
