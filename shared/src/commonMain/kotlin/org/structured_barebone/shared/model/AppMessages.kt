package org.structured_barebone.shared.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MessageSeverity { INFO, SUCCESS, WARNING, ERROR }

/** What a message says, as data: the UI turns it into localized text, so a language change never leaves old text behind. */
sealed interface MessageContent

/**
 * A text named by its [code]. The `MessageTexts` tables of `:ui` map codes to localized resources; a feature adds its
 * own, with its module id in front (`notes.archived`).
 *
 * @property args values for the placeholders of the text. Pass numbers, `Money` and `Instant` as they are: they are
 * formatted when the text is drawn.
 */
data class CodedText(val code: String, val args: List<Any> = emptyList()) : MessageContent {
    constructor(code: String, vararg args: Any) : this(code, args.toList())
}

/** The codes the base has texts for, besides those of the backend. */
object TextCodes {
    const val SAVED = "common.saved"
    const val DELETED = "common.deleted"
    const val FIELD_REQUIRED = "field.required"
    const val FIELD_INVALID = "field.invalid"

    /** The app has no page for a link, or its address is not valid. */
    const val LINK_NOT_OPENED = "link.not_opened"

    /** A link of the sign-in, for example to reset a password, was opened by somebody who is signed in. */
    const val LINK_NEEDS_SIGN_OUT = "link.needs_sign_out"
}

/** A message for the user: an [AppError] or a [CodedText]. */
data class AppMessage(val severity: MessageSeverity, val content: MessageContent) {
    companion object {
        fun success(code: String = TextCodes.SAVED, vararg args: Any) =
            AppMessage(MessageSeverity.SUCCESS, CodedText(code, args.toList()))
    }
}

/** The one message strip of the app. Posting replaces the current message; the shell shows and dismisses it. */
class AppMessages {
    private val mutableCurrent = MutableStateFlow<AppMessage?>(null)
    val current: StateFlow<AppMessage?> = mutableCurrent.asStateFlow()

    fun post(message: AppMessage) {
        mutableCurrent.value = message
    }

    fun dismiss() {
        mutableCurrent.value = null
    }
}
