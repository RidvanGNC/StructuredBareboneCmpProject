package org.structured_barebone.packages.account.session

import org.structured_barebone.packages.account.data.AccountErrorCodes
import org.structured_barebone.packages.account.resources.*
import org.structured_barebone.ui.MessageTexts

/** The codes of the texts this package shows as a message or at a field. */
internal object AccountTexts {
    const val PASSWORD_LENGTH = "account.password_length"
    const val CODE_UNREADABLE = "account.code_unreadable"
    const val CONFIRMATION_RESENT = "account.confirmation_resent"
    const val EMAIL_CONFIRMED = "account.email_confirmed"
    const val PASSWORD_CHANGED = "account.password_changed"
    const val DELETED = "account.deleted"

    /** Messages for somebody who is not signed in. */
    val BEFORE_SIGN_IN = setOf(CONFIRMATION_RESENT, EMAIL_CONFIRMED, PASSWORD_CHANGED, DELETED)

    val table = MessageTexts(
        mapOf(
            PASSWORD_LENGTH to Res.string.account_error_password_length,
            CODE_UNREADABLE to Res.string.account_error_code_unreadable,
            CONFIRMATION_RESENT to Res.string.account_confirm_resent,
            EMAIL_CONFIRMED to Res.string.account_confirmed,
            PASSWORD_CHANGED to Res.string.account_password_changed,
            DELETED to Res.string.account_deleted,
            AccountErrorCodes.DISPOSABLE_EMAIL to Res.string.account_error_disposable_email,
            AccountErrorCodes.INVALID_TOKEN to Res.string.account_error_invalid_token,
            AccountErrorCodes.CURRENT_PASSWORD_INVALID to Res.string.account_error_current_password,
        ),
    )
}
