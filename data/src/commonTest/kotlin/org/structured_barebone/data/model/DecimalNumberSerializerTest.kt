package org.structured_barebone.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import org.structured_barebone.data.client.apiJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DecimalNumberSerializerTest {
    @Serializable
    private data class Priced(@Serializable(with = DecimalNumberSerializer::class) val price: String)

    @Test
    fun every_digit_of_an_amount_survives_reading_and_writing() {
        // As a Double this would become 90071992547409940.
        val json = """{"price":90071992547409931.10}"""

        val item = apiJson.decodeFromString<Priced>(json)

        assertEquals("90071992547409931.10", item.price)
        assertEquals(json, apiJson.encodeToString(item))
    }

    @Test
    fun text_that_is_no_number_is_not_sent() {
        assertFailsWith<IllegalArgumentException> { apiJson.encodeToString(Priced("1,5")) }
    }

    @Test
    fun an_answer_without_a_plain_number_cannot_be_read() {
        listOf("null", "true", "\"\"", "\"abc\"", "1e3").forEach { value ->
            assertFailsWith<SerializationException>(value) { apiJson.decodeFromString<Priced>("""{"price":$value}""") }
        }
    }
}
