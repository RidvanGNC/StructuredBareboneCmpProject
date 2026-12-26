package org.structured_barebone.data.domain

import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.Result

/** Who is signed in. Every kind of sign-in has to answer this; read it from `CurrentUser`, which asks once per session. */
interface UserRepository {
    /** The signed-in user. Also used to check that a stored session is still valid. */
    suspend fun profile(): Result<UserProfile>
}

/** Accounts with email and password. */
interface AuthRepository : UserRepository {
    /** Signs in with email and password; on success the token pair is stored and the session is open. */
    suspend fun login(email: String, password: String): Result<Unit>
}
