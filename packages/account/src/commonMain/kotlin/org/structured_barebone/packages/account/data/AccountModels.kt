package org.structured_barebone.packages.account.data

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
internal class RegisterRequest(val email: String, val password: String)

@Serializable
internal class EmailRequest(val email: String)

@Serializable
internal class ConfirmEmailRequest(val userId: String, val token: String)

@Serializable
internal class ResetPasswordRequest(val userId: String, val token: String, val newPassword: String)

@Serializable
internal class ChangePasswordRequest(val currentPassword: String, val newPassword: String)

@Serializable
internal class DeleteAccountRequest(val currentPassword: String)

/**
 * A device the user is signed in on.
 *
 * @property lastActiveAt the sign-in or the last renewal of the token.
 * @property current whether it is this device; the backend does not say so yet.
 */
@Serializable
internal data class AccountSession(
    val id: String,
    val lastActiveAt: Instant,
    val expiresAt: Instant,
    val current: Boolean = false,
)
