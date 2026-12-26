package org.structured_barebone.shared.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DecimalTest {
    private fun input(text: String, digits: Int = 2, negative: Boolean = false) = decimalInput(text, digits, negative)

    @Test
    fun the_field_takes_a_number_with_either_separator_while_it_is_typed() {
        assertEquals("12", input("12"))
        assertEquals("12.", input("12,"))
        assertEquals("12.5", input("12,5"))
        assertEquals("12.5", input(" 12.5 "))
        assertEquals("", input(""))
        assertEquals("-", input("-", negative = true))
    }

    @Test
    fun the_field_refuses_what_is_no_number_or_not_allowed() {
        assertNull(input("12a"))
        assertNull(input("-1"))
        assertNull(input("1.234,56"), "Thousands separators are not guessed")
        assertNull(input("1.234"))
        assertNull(input("1.5", digits = 0))
        assertNull(input("1-2", negative = true))
    }

    @Test
    fun finished_text_becomes_a_plain_decimal() {
        assertEquals("12", "12.".toDecimalOrNull())
        assertEquals("0.5", ".5".toDecimalOrNull())
        assertEquals("-0.50", "-.50".toDecimalOrNull())
        assertEquals("7", "007".toDecimalOrNull())
        assertEquals("0", "0".toDecimalOrNull())
        listOf("", "-", ".", "a", "1.2.3").forEach { assertNull(it.toDecimalOrNull(), it) }
    }
}
