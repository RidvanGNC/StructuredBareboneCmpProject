package org.structured_barebone.data.client

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import org.structured_barebone.data.model.RefreshRequest
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.data.model.TokenPair

/**
 * How a session is kept alive and ended on the server. A product with another kind of sign-in, for example a device
 * key, registers its own in Koin; see "Another way to sign in" in `data/README.md`.
 *
 * The refresh token is a secret whose meaning only the method knows. It is stored in the secure key store, so it may
 * just as well be a long-lived key that every refresh returns unchanged.
 */
interface SessionMethod {
    /**
     * Exchanges [refreshToken] for a new pair. Called at most once at a time per session.
     *
     * @param client sends no session token and does not check the answer; see [requireSuccess].
     * @throws ServerException when the server refuses.
     */
    suspend fun refresh(client: HttpClient, refreshToken: String): TokenPair

    /**
     * True for a definite "no" to the refresh token, which ends the session; anything else is temporary. A 400 with an
     * error code means that the stored token can never be accepted; without a code it comes from something in between,
     * such as a proxy.
     */
    fun isRejection(error: ServerException): Boolean = error.status == 401 || error.status == 400 && error.problem?.code != null

    /**
     * Tells the server that the user signed out here. Mark the request with [withoutSessionHeaders]: a header the server
     * refuses, such as a tenant the user was removed from, must not keep the session alive there.
     *
     * @param client sends the session token.
     */
    suspend fun revoke(client: HttpClient, refreshToken: String)
}

/** Turns a refusal into the [ServerException] that [SessionMethod.isRejection] judges. */
suspend fun HttpResponse.requireSuccess(): HttpResponse =
    if (status.isSuccess()) this else throw ServerException(status.value, parseProblem(bodyAsText()))

/** The backend's accounts: single-use refresh tokens (`/identity/refresh` and `/identity/logout`). */
class AccountSessionMethod(private val config: AppConfig) : SessionMethod {
    override suspend fun refresh(client: HttpClient, refreshToken: String): TokenPair =
        client.send(IdentityPaths.REFRESH, refreshToken).requireSuccess().body()

    override suspend fun revoke(client: HttpClient, refreshToken: String) {
        client.send(IdentityPaths.LOGOUT, refreshToken) { withoutSessionHeaders() }
    }

    private suspend fun HttpClient.send(path: String, refreshToken: String, configure: HttpRequestBuilder.() -> Unit = {}) =
        post(config.identityUrl(path)) {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(refreshToken))
            configure()
        }
}
