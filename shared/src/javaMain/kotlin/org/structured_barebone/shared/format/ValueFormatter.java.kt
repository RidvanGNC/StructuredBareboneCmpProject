package org.structured_barebone.shared.format

import java.math.BigDecimal
import java.text.DateFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Instant

actual fun valueFormatter(localeTag: String, timeZone: String?): ValueFormatter =
    JavaValueFormatter(Locale.forLanguageTag(localeTag), timeZone?.let(TimeZone::getTimeZone) ?: TimeZone.getDefault())

internal actual fun processLocaleTag(): String = Locale.getDefault().toLanguageTag()

/**
 * java.text instead of java.time, which Android has only since API 26. The formats are not thread-safe, so every call
 * makes its own.
 */
private class JavaValueFormatter(private val locale: Locale, private val zone: TimeZone) : ValueFormatter {
    override val decimalSeparator: Char = DecimalFormatSymbols.getInstance(locale).decimalSeparator

    override fun number(value: Long): String = NumberFormat.getIntegerInstance(locale).format(value).withPlainSpaces()

    override fun number(value: Double, maxFractionDigits: Int): String =
        NumberFormat.getNumberInstance(locale).withDigits(0, maxFractionDigits).format(value).withPlainSpaces()

    override fun percent(fraction: Double, maxFractionDigits: Int): String =
        NumberFormat.getPercentInstance(locale).withDigits(0, maxFractionDigits).format(fraction).withPlainSpaces()

    override fun money(value: Money): String {
        val amount = BigDecimal(value.amount)
        val usedDigits = amount.stripTrailingZeros().scale().coerceAtLeast(0)
        val currency = try {
            Currency.getInstance(value.currency)
        } catch (_: IllegalArgumentException) {
            // A code this system does not know yet.
            val number = NumberFormat.getNumberInstance(locale).withDigits(usedDigits, usedDigits).format(amount)
            return "$number\u00A0${value.currency}".withPlainSpaces()
        }
        val usualDigits = currency.defaultFractionDigits.coerceAtLeast(0)
        val format = NumberFormat.getCurrencyInstance(locale).withDigits(usualDigits, maxOf(usualDigits, usedDigits))
        format.currency = currency
        return format.format(amount).withPlainSpaces().replace(CODE_TOUCHES_NUMBER, "\u00A0")
    }

    override fun date(value: Instant): String = day(value, zone)

    override fun dateTime(value: Instant): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).text(value, zone)

    override fun calendarDate(isoDate: String): String = day(startOfDayUtc(isoDate), TimeZone.getTimeZone("UTC"))

    private fun day(value: Instant, zone: TimeZone) = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).text(value, zone)

    private fun DateFormat.text(value: Instant, zone: TimeZone): String {
        timeZone = zone
        return format(Date(value.toEpochMilliseconds())).withPlainSpaces()
    }

    private fun NumberFormat.withDigits(min: Int, max: Int) = apply {
        maximumFractionDigits = max
        minimumFractionDigits = min
    }

    private companion object {
        /** Android writes "TRY 5.00", the desktop "TRY5.00": the space is added where it is missing. */
        val CODE_TOUCHES_NUMBER = Regex("""(?<=\p{L})(?=\d)|(?<=\d)(?=\p{L})""")
    }
}
