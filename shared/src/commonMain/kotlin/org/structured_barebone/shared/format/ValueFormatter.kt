package org.structured_barebone.shared.format

import org.structured_barebone.shared.model.AppLanguage
import kotlin.time.Instant

/**
 * Writes values the way the readers of one language and region do. Call it where text is drawn and never keep the
 * result in state, so that it changes with the language. The exact text follows the system's language data and may
 * differ slightly between platforms and versions; spaces inside it never break a line.
 */
interface ValueFormatter {
    /** The sign between the whole and the fractional part of a number. */
    val decimalSeparator: Char

    fun number(value: Long): String

    /** Rounded to [maxFractionDigits]; trailing zeros are left out. For measurements, not for [money]. */
    fun number(value: Double, maxFractionDigits: Int = 2): String

    /** [fraction] is the share of one: 0.25 is 25 percent. */
    fun percent(fraction: Double, maxFractionDigits: Int = 0): String

    /** With the usual number of decimals of the currency, or with more when the amount has more: never rounded. */
    fun money(value: Money): String

    /** The day of [value] in the time zone of the device. */
    fun date(value: Instant): String

    /** Day and time (without seconds) of [value] in the time zone of the device. */
    fun dateTime(value: Instant): String

    /** A day without time and zone, such as a birthday or a due date, from its ISO form `2026-03-09`. */
    fun calendarDate(isoDate: String): String
}

/**
 * The formatter for a BCP 47 language tag, by default the one of the app ([appLocaleTag]).
 *
 * @param timeZone IANA name such as `Europe/Istanbul`; null is the time zone of the device.
 */
expect fun valueFormatter(localeTag: String = appLocaleTag(), timeZone: String? = null): ValueFormatter

/** The language and region the process runs with; the language picked in the app is already applied to it. */
internal expect fun processLocaleTag(): String

/**
 * The language and region the texts of the app are shown in. On a device whose language the app does not have, the
 * texts are English, so numbers and dates are too.
 */
fun appLocaleTag(processTag: String = processLocaleTag()): String {
    val language = processTag.substringBefore('-')
    return if (AppLanguage.entries.any { it.tag == language }) processTag else FALLBACK_TAG
}

private const val FALLBACK_TAG = "en"

internal fun startOfDayUtc(isoDate: String): Instant = Instant.parse("${isoDate}T00:00:00Z")

/** Newer language data puts a narrow non-breaking space before AM and PM, which many fonts do not have. */
internal fun String.withPlainSpaces(): String = replace('\u202F', '\u00A0')
