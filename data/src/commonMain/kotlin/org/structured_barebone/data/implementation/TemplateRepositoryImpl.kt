package org.structured_barebone.data.implementation

import kotlinx.coroutines.delay
import org.structured_barebone.data.domain.TemplateRepository
import org.structured_barebone.data.model.SampleRecord
import org.structured_barebone.data.model.SampleRecordQuery
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Page
import org.structured_barebone.shared.model.Result

/**
 * Local fixture data only; nothing here talks to a server.
 *
 * @param guestLimit how many records a guest sees, the newest ones; null for all. A real server enforces this itself.
 */
class TemplateRepositoryImpl(private val guestLimit: () -> Int? = { null }) : BaseRepository(), TemplateRepository {
    private val records = List(RECORD_COUNT) { index ->
        val number = index + 1
        SampleRecord(id = number, title = "Sample record $number", open = number % DONE_EVERY != 0)
    }

    override suspend fun template(): Result<String> = safeCall { "Template Data" }

    override suspend fun records(query: SampleRecordQuery, cursor: String?): Result<Page<SampleRecord>> = safeCall {
        delay(ANSWER_MILLIS)
        val matches = records.takeLast(guestLimit() ?: records.size)
            .filter { it.title.contains(query.text.trim(), ignoreCase = true) && (it.open || !query.openOnly) }
            .let { if (query.newestFirst) it.asReversed() else it }
        val start = cursor?.toInt() ?: 0
        val end = start + PAGE_SIZE
        Page(matches.drop(start).take(PAGE_SIZE), nextCursor = end.toString().takeIf { end < matches.size })
    }

    override suspend fun record(id: Int): Result<SampleRecord> =
        records.firstOrNull { it.id == id }?.let { Result.Success(it) } ?: Result.Error(AppError(ErrorKind.NOT_FOUND))

    private companion object {
        const val RECORD_COUNT = 1_000
        const val DONE_EVERY = 3
        const val PAGE_SIZE = 20

        /** Long enough to see the skeletons and the "loading more" row. */
        const val ANSWER_MILLIS = 400L
    }
}
