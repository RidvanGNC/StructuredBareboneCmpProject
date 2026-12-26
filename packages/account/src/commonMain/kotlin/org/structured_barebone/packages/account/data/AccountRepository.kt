package org.structured_barebone.packages.account.data

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.implementation.BaseRepository
import org.structured_barebone.shared.model.Result

/** Endpoints of the backend's identity module; see `contracts/backend/v1.json`. */
internal object AccountPaths {
    const val REGISTER = "/register"
    const val CONFIRM_EMAIL = "/confirm-email"
    const val RESEND_CONFIRMATION = "/resend-confirmation"
    const val FORGOT_PASSWORD = "/forgot-password"
    const val RESET_PASSWORD = "/reset-password"
    const val CHANGE_PASSWORD = "/change-password"
    const val SESSIONS = "/me/sessions"

    /** Not in the contract yet (backend gap BE-11). */
    const val DELETE_ACCOUNT = "/delete-account"
}

/** The error codes of these endpoints that have a text of their own. */
internal object AccountErrorCodes {
    const val DISPOSABLE_EMAIL = "auth.email.disposable"
    const val INVALID_TOKEN = "auth.invalid_token"

    /** A 400: the session stays. Also the answer while the account is locked after too many attempts. */
    const val CURRENT_PASSWORD_INVALID = "auth.current_password_invalid"
    const val SESSION_NOT_FOUND = "identity.session.not_found"
}

/**
 * The account endpoints. The server accepts [register], [resendConfirmation] and [forgotPassword] in the same way
 * whether or not it knows the address, so a success says nothing about that, and neither may the screens.
 */
internal class AccountRepository(private val httpClient: HttpClient, private val config: AppConfig) : BaseRepository() {
    suspend fun register(email: String, password: String) = send(AccountPaths.REGISTER, RegisterRequest(email.trim(), password))

    suspend fun confirmEmail(code: MailedCode) =
        send(AccountPaths.CONFIRM_EMAIL, ConfirmEmailRequest(code.userId, code.token))

    /** The new message makes the tokens sent before invalid. */
    suspend fun resendConfirmation(email: String) = send(AccountPaths.RESEND_CONFIRMATION, EmailRequest(email.trim()))

    suspend fun forgotPassword(email: String) = send(AccountPaths.FORGOT_PASSWORD, EmailRequest(email.trim()))

    /** Also confirms the address and ends every session of the user. */
    suspend fun resetPassword(code: MailedCode, newPassword: String) =
        send(AccountPaths.RESET_PASSWORD, ResetPasswordRequest(code.userId, code.token, newPassword))

    /** Ends every session of the user, this one too: its access token still works for some minutes, its refresh token does not. */
    suspend fun changePassword(currentPassword: String, newPassword: String) =
        send(AccountPaths.CHANGE_PASSWORD, ChangePasswordRequest(currentPassword, newPassword))

    suspend fun sessions(): Result<List<AccountSession>> =
        safeCall { httpClient.get(config.identityUrl(AccountPaths.SESSIONS)).body() }

    /** The device can use its access token for some minutes more; then its refresh is refused. */
    suspend fun endSession(id: String): Result<Unit> =
        safeCall { httpClient.delete(config.identityUrl("${AccountPaths.SESSIONS}/$id")) }

    /**
     * Deletes the account of the signed-in user. The interface is a proposal for BE-11, in the style of
     * `change-password`: a wrong password is a 400 `auth.current_password_invalid`. A POST, because it carries a password
     * and must not be repeated automatically: the second attempt would fail for an account that is already gone.
     */
    suspend fun deleteAccount(currentPassword: String) = send(AccountPaths.DELETE_ACCOUNT, DeleteAccountRequest(currentPassword))

    private suspend inline fun <reified T : Any> send(path: String, body: T): Result<Unit> = safeCall {
        httpClient.post(config.identityUrl(path)) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }
}
