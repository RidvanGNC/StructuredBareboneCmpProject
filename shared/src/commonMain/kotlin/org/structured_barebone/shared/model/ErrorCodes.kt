package org.structured_barebone.shared.model

/** The values of [AppError.code] the app reacts to. The complete list belongs to the backend. */
object ErrorCodes {
    /** The email or the password is wrong. The only code that may be shown as such. */
    const val INVALID_CREDENTIALS = "auth.invalid_credentials"

    /** The password is right, but the owner of the email address has not confirmed it yet. */
    const val EMAIL_NOT_CONFIRMED = "auth.email_not_confirmed"

    /** The session is valid but its account no longer exists. */
    const val USER_NOT_FOUND = "identity.user.not_found"

    /** The record lies outside what a guest may see, or does not exist; the server does not say which. */
    const val GUEST_LIMIT = "auth.guest_limit"

    /** Set by the app, not by the server: somebody was signed in and the session ended by itself. */
    const val SESSION_EXPIRED = "session.expired"

    /** A 409 with the meaning of a 412: someone changed the record while the server was saving this change. */
    const val CONCURRENCY_CONFLICT = "persistence.concurrency_conflict"

    /** The first request with this idempotency key is still being carried out; ask again later with the same key. */
    const val IDEMPOTENCY_IN_PROGRESS = "request.idempotency_in_progress"
}
