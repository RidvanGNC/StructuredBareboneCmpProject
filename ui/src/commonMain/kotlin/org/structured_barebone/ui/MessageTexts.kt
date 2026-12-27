package org.structured_barebone.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.shared.format.Money
import org.structured_barebone.shared.format.ValueFormatter
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.FormErrors
import org.structured_barebone.shared.model.TextCodes
import org.structured_barebone.ui.resources.*
import kotlin.time.Instant

/**
 * Localized texts by code: error codes of the backend ([AppError.code]), codes of refused fields and the codes of
 * [CodedText] messages. A feature adds a table for its own codes in its Koin module, under a name of its own:
 * `single(named("notes")) { MessageTexts(mapOf("notes.archived" to Res.string.notes_archived)) }`.
 *
 * @property plurals texts with a count, for a [CodedText] whose first argument is that whole number.
 */
class MessageTexts(
    internal val byCode: Map<String, StringResource>,
    internal val plurals: Map<String, PluralStringResource> = emptyMap(),
) {
    operator fun plus(other: MessageTexts) = MessageTexts(byCode + other.byCode, plurals + other.plurals)
}

/** The texts of the base. The error codes here are those whose kind alone would mislead the user. */
val BaseMessageTexts = MessageTexts(
    mapOf(
        TextCodes.SAVED to Res.string.message_saved,
        TextCodes.DELETED to Res.string.message_deleted,
        TextCodes.FIELD_REQUIRED to Res.string.field_required,
        TextCodes.FIELD_INVALID to Res.string.field_invalid,
        TextCodes.LINK_NOT_OPENED to Res.string.link_not_opened,
        TextCodes.LINK_NEEDS_SIGN_OUT to Res.string.link_needs_sign_out,
        ErrorCodes.SESSION_EXPIRED to Res.string.error_session_expired,
        ErrorCodes.GUEST_LIMIT to Res.string.error_guest_limit,
        ErrorCodes.EMAIL_NOT_CONFIRMED to Res.string.error_email_not_confirmed,
        "persistence.duplicate_key" to Res.string.error_duplicate,
    ),
)

/** All tables of the app; the shell provides those of the features. */
val LocalMessageTexts = staticCompositionLocalOf { BaseMessageTexts }

/** The text for an error: that of its code, how long to wait, or that of its kind. */
@Composable
fun errorText(error: AppError): String {
    val byCode = error.code?.let { LocalMessageTexts.current.byCode[it] }
    val wait = error.retryAfterSeconds?.takeIf { error.kind == ErrorKind.RATE_LIMITED && it > 0 }
    return when {
        byCode != null -> stringResource(byCode)
        wait == null -> stringResource(error.kind.messageResource())
        wait < SECONDS_PER_MINUTE -> pluralStringResource(Res.plurals.error_rate_limited_seconds, wait.toInt(), wait)
        else -> {
            val minutes = ((wait + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE).toInt()
            pluralStringResource(Res.plurals.error_rate_limited_minutes, minutes, minutes)
        }
    }
}

/** The text for the error line of [field], or null when the field is fine. */
@Composable
fun fieldErrorText(errors: FormErrors, field: String): String? =
    errors.fields[field]?.let { codedText(it, fallback = Res.string.field_invalid) }

/** The text for [text], or [fallback] when no table knows its code. */
@Composable
internal fun codedText(text: CodedText, fallback: StringResource): String {
    val texts = LocalMessageTexts.current
    val formatter = rememberValueFormatter()
    val args = text.args.map { formatter.argument(it) }.toTypedArray()
    val single = texts.byCode[text.code]
    val plural = texts.plurals[text.code]
    return when {
        single != null -> stringResource(single, *args)
        plural != null -> pluralStringResource(plural, (text.args.firstOrNull() as? Number)?.toInt() ?: 0, *args)
        else -> stringResource(fallback)
    }
}

private fun ValueFormatter.argument(value: Any): String = when (value) {
    is Int -> number(value.toLong())
    is Long -> number(value)
    is Double -> number(value)
    is Money -> money(value)
    is Instant -> date(value)
    else -> value.toString()
}

private const val SECONDS_PER_MINUTE = 60
