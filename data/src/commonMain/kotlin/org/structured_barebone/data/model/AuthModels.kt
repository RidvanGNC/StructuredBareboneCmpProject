package org.structured_barebone.data.model

import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(val email: String, val password: String)

/**
 * The signed-in user as the server describes them. Read it from `CurrentUser`.
 *
 * @property email empty when the kind of sign-in knows no address.
 * @property displayName absent until the backend knows a name.
 * @property permissions keys such as `notes.note.write`, collected from the roles. They shape the interface only: the
 * server authorizes every request.
 */
@Serializable
data class UserProfile(
    val id: String,
    val email: String,
    val displayName: String? = null,
    val emailConfirmed: Boolean = false,
    val roles: List<String> = emptyList(),
    val permissions: Set<String> = emptySet(),
)
