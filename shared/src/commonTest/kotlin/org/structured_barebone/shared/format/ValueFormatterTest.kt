package org.structured_barebone.shared.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Runs on the desktop and on the Android target. A space in an expected text stands for a non-breaking space. */
class ValueFormatterTest {
    private val english = valueFormatter("en-US", "Europe/Istanbul")
    private val turkish = valueFormatter("tr-TR", "Europe/Istanbul")

    private fun assertText(expected: String, actual: String) = assertEquals(expected, actual.replace('\u00A0', ' '))

    @Test
    fun numbers_use_the_separators_of_the_language() {
        assertText("1,234,567", english.number(1_234_567))
        assertText("1.234.567", turkish.number(1_234_567))
        assertText("1,234.57", english.number(1234.567))
        assertText("1.234,57", turkish.number(1234.567))
        assertText("12.5", english.number(12.50))
        assertText("-3,1", turkish.number(-3.14, maxFractionDigits = 1))
        assertEquals('.', english.decimalSeparator)
        assertEquals(',', turkish.decimalSeparator)
    }

    @Test
    fun the_percent_sign_is_on_the_side_of_the_language() {
        assertText("26%", english.percent(0.256))
        assertText("%26", turkish.percent(0.256))
        assertText("25.6%", english.percent(0.256, maxFractionDigits = 1))
        assertText("%25,6", turkish.percent(0.256, maxFractionDigits = 1))
    }

    @Test
    fun money_has_the_symbol_and_the_decimals_of_its_currency() {
        assertText("$1,234.50", english.money(Money("1234.5", "USD")))
        assertText("₺1.234,50", turkish.money(Money("1234.5", "TRY")))
        assertText("TRY 1,234.50", english.money(Money("1234.5", "TRY")))
        assertText("-₺3,00", turkish.money(Money("-3", "TRY")))
        assertText("¥1,234", english.money(Money("1234.00", "JPY")))
    }

    @Test
    fun a_language_without_a_region_works_too() {
        assertText("$1,234.50", valueFormatter("en").money(Money("1234.50", "USD")))
        assertText("₺1.234,50", valueFormatter("tr").money(Money("1234.50", "TRY")))
    }

    @Test
    fun money_is_never_rounded() {
        assertText("$90,071,992,547,409,931.01", english.money(Money("90071992547409931.01", "USD")))
        assertText("$0.005", english.money(Money("0.005", "USD")))
        assertText("₺0,125", turkish.money(Money("0.1250", "TRY")))
    }

    @Test
    fun an_amount_with_an_unknown_currency_is_still_shown() {
        // The desktop does not know the code and writes "1,234.5 QQQ"; Android and iOS write "QQQ 1,234.50".
        val text = english.money(Money("1234.50", "QQQ"))
        assertTrue("QQQ" in text && "1,234.5" in text, text)
    }

    @Test
    fun money_refuses_anything_but_a_plain_decimal_and_a_currency_code() {
        listOf("", "1,5", "1.", "1e3", "NaN").forEach { assertFailsWith<IllegalArgumentException>(it) { Money(it, "TRY") } }
        listOf("", "try", "TL", "₺").forEach { assertFailsWith<IllegalArgumentException>(it) { Money("1", it) } }
    }

    @Test
    fun dates_follow_the_language_and_the_time_zone() {
        val lateEvening = Instant.parse("2026-03-09T21:30:00Z") // half past midnight in Istanbul

        assertText("Mar 10, 2026", english.date(lateEvening))
        assertText("10 Mar 2026", turkish.date(lateEvening))
        assertText("Mar 10, 2026, 12:30 AM", english.dateTime(lateEvening))
        assertText("10 Mar 2026 00:30", turkish.dateTime(lateEvening))
        assertText("Mar 9, 2026", valueFormatter("en-US", "UTC").date(lateEvening))
    }

    @Test
    fun a_calendar_date_is_the_same_day_everywhere() {
        listOf("Pacific/Honolulu", "UTC", "Pacific/Auckland").forEach { zone ->
            assertText("Mar 9, 2026", valueFormatter("en-US", zone).calendarDate("2026-03-09"))
        }
    }

    @Test
    fun formats_are_english_when_the_app_has_no_texts_in_the_language_of_the_device() {
        assertEquals("tr-TR", appLocaleTag("tr-TR"))
        assertEquals("en-GB", appLocaleTag("en-GB"))
        assertEquals("en", appLocaleTag("de-DE"))
        assertEquals("en", appLocaleTag(""))
    }
}
