package org.structured_barebone.data.implementation

import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.model.SampleRecord
import org.structured_barebone.data.model.SampleRecordQuery
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Page
import org.structured_barebone.shared.model.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TemplateRepositoryTest {
    private val repository = TemplateRepositoryImpl()

    private suspend fun page(query: SampleRecordQuery, cursor: String? = null): Page<SampleRecord> =
        assertIs<Result.Success<Page<SampleRecord>>>(repository.records(query, cursor)).data

    @Test
    fun the_pages_cover_every_record_once() = runTest {
        val ids = mutableListOf<Int>()
        var cursor: String? = null
        do {
            val page = page(SampleRecordQuery(newestFirst = false), cursor)
            ids += page.items.map { it.id }
            cursor = page.nextCursor
        } while (cursor != null)

        assertEquals((1..1_000).toList(), ids)
    }

    @Test
    fun text_filter_and_sort_order_are_applied() = runTest {
        val page = page(SampleRecordQuery(text = " RECORD 99", openOnly = true, newestFirst = true))

        assertEquals(listOf(998, 997, 995, 994, 992, 991), page.items.map { it.id })
        assertTrue(page.items.all { it.open })
        assertEquals(null, page.nextCursor)
    }

    @Test
    fun a_record_is_found_by_its_id() = runTest {
        assertEquals(7, assertIs<Result.Success<SampleRecord>>(repository.record(7)).data.id)
        assertEquals(ErrorKind.NOT_FOUND, assertIs<Result.Error>(repository.record(1_001)).error.kind)
    }
}
