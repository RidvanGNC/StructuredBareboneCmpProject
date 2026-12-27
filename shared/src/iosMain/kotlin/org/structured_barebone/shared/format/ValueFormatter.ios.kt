package org.structured_barebone.shared.format

import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSDateFormatterStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSNumberFormatterPercentStyle
import platform.Foundation.NSNumberFormatterStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.preferredLanguages
import platform.Foundation.timeZoneWithName
import kotlin.time.Instant

// Unverified: compiled only, no Mac was available to run it.
actual fun valueFormatter(localeTag: String, timeZone: String?): ValueFormatter = IosValueFormatter(
    NSLocale(localeIdentifier = localeTag),
    timeZone?.let { NSTimeZone.timeZoneWithName(it) } ?: NSTimeZone.localTimeZone,
)

/** The same source Compose Resources use, so texts and formats always have the same language. */
internal actual fun processLocaleTag(): String = NSLocale.preferredLanguages.firstOrNull() as? String ?: ""

private class IosValueFormatter(private val locale: NSLocale, private val zone: NSTimeZone) : ValueFormatter {
    override val decimalSeparator: Char = numbers(NSNumberFormatterDecimalStyle).decimalSeparator.first()

    override fun number(value: Long): String =
        numbers(NSNumberFormatterDecimalStyle).text(NSNumber(longLong = value))

    override fun number(value: Double, maxFractionDigits: Int): String =
        numbers(NSNumberFormatterDecimalStyle).withDigits(0, maxFractionDigits).text(NSNumber(double = value))

    override fun percent(fraction: Double, maxFractionDigits: Int): String =
        numbers(NSNumberFormatterPercentStyle).withDigits(0, maxFractionDigits).text(NSNumber(double = fraction))

    override fun money(value: Money): String {
        val format = numbers(NSNumberFormatterCurrencyStyle)
        format.currencyCode = value.currency
        val usualDigits = format.maximumFractionDigits.toInt()
        val digits = value.exactDigits(
            minFractionDigits = usualDigits,
            groupingSeparator = format.currencyGroupingSeparator,
            decimalSeparator = format.currencyDecimalSeparator,
            groupSize = format.groupingSize.toInt(),
            higherGroupSize = format.secondaryGroupingSize.toInt(),
        )
        // The formatter turns every number into a double, which rounds long amounts. So it only shows where the sign and
        // the symbol go, on a one that the exact digits then replace.
        val pattern = format.withDigits(0, 0).text(NSNumber(int = if (value.isNegative) -1 else 1))
        return pattern.replaceFirst("1", digits)
    }

    override fun date(value: Instant): String = text(value, NSDateFormatterNoStyle, zone)

    override fun dateTime(value: Instant): String = text(value, NSDateFormatterShortStyle, zone)

    override fun calendarDate(isoDate: String): String =
        text(startOfDayUtc(isoDate), NSDateFormatterNoStyle, NSTimeZone.timeZoneWithName("UTC") ?: zone)

    private fun numbers(style: NSNumberFormatterStyle) = NSNumberFormatter().also {
        it.locale = locale
        it.numberStyle = style
    }

    private fun NSNumberFormatter.withDigits(min: Int, max: Int) = apply {
        maximumFractionDigits = max.toULong()
        minimumFractionDigits = min.toULong()
    }

    private fun NSNumberFormatter.text(value: NSNumber): String = stringFromNumber(value).orEmpty().withPlainSpaces()

    private fun text(value: Instant, time: NSDateFormatterStyle, zone: NSTimeZone): String {
        val format = NSDateFormatter()
        format.locale = locale
        format.timeZone = zone
        format.dateStyle = NSDateFormatterMediumStyle
        format.timeStyle = time
        return format.stringFromDate(NSDate.dateWithTimeIntervalSince1970(value.toEpochMilliseconds() / 1000.0)).withPlainSpaces()
    }
}
