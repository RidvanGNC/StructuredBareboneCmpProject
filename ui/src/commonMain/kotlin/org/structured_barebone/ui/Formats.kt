package org.structured_barebone.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.shared.format.ValueFormatter
import org.structured_barebone.shared.format.appLocaleTag
import org.structured_barebone.shared.format.valueFormatter
import org.structured_barebone.ui.resources.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The number, money and date formats of the language the app is shown in. */
@Composable
fun rememberValueFormatter(): ValueFormatter {
    val localeTag = appLocaleTag()
    return remember(localeTag) { valueFormatter(localeTag) }
}

/**
 * "5 minutes ago", "in 2 days"; a time more than a week away is a date. The text is of the moment it is drawn: a screen
 * that stays open passes a [now] that moves on.
 */
@Composable
fun relativeTime(value: Instant, now: Instant = Clock.System.now()): String {
    val past = value <= now
    val distance = (now - value).absoluteValue
    val minutes = distance.inWholeMinutes.toInt()
    val hours = distance.inWholeHours.toInt()
    val days = distance.inWholeDays.toInt()
    return when {
        distance < 1.minutes -> stringResource(Res.string.time_now)
        distance < 1.hours -> pluralStringResource(if (past) Res.plurals.time_minutes_ago else Res.plurals.time_in_minutes, minutes, minutes)
        distance < 1.days -> pluralStringResource(if (past) Res.plurals.time_hours_ago else Res.plurals.time_in_hours, hours, hours)
        distance < 7.days -> pluralStringResource(if (past) Res.plurals.time_days_ago else Res.plurals.time_in_days, days, days)
        else -> rememberValueFormatter().date(value)
    }
}
