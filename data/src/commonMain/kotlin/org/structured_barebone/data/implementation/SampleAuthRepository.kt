package org.structured_barebone.data.implementation

import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result

/** A made-up account. The sign-in screen shows its password, so it must never be a real one. */
class SampleAccount(val profile: UserProfile, val password: String)

/**
 * The accounts of an app that runs with accounts but without a backend. Register other ones in Koin to try the roles
 * and permissions of a feature.
 */
class SampleAccounts(
    val all: List<SampleAccount> = listOf(
        SampleAccount(sampleUser("admin", "Sample Admin"), "sample-password"),
        SampleAccount(sampleUser("member", "Sample Member"), "sample-password"),
    ),
)

private fun sampleUser(role: String, name: String) =
    UserProfile(id = "sample-$role", email = "$role@example.test", displayName = name, emailConfirmed = true, roles = listOf(role))

/**
 * Sign-in with [SampleAccounts]; nothing here talks to a server. Used only while `AppConfig.usesSampleAccounts` is true,
 * which a release build never is.
 */
class SampleAuthRepository(
    private val accounts: SampleAccounts,
    private val tokens: TokenProvider,
) : AuthRepository {
    override suspend fun login(email: String, password: String): Result<Unit> {
        val account = accounts.all.find { it.profile.email.equals(email.trim(), ignoreCase = true) && it.password == password }
            ?: return Result.Error(AppError(ErrorKind.UNAUTHORIZED, code = ErrorCodes.INVALID_CREDENTIALS))
        tokens.save(accessToken = account.profile.id, refreshToken = account.profile.id)
        return Result.Success(Unit)
    }

    override suspend fun profile(): Result<UserProfile> {
        val id = tokens.accessToken()
        return accounts.all.find { it.profile.id == id }?.let { Result.Success(it.profile) }
            ?: Result.Error(AppError(ErrorKind.UNAUTHORIZED))
    }
}
