package org.structured_barebone.data.client

import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import org.structured_barebone.data.model.RefreshRequest

/** Sign-out step that tells the server to revoke this device's refresh token (`POST /identity/logout`). */
class RevokeSessionStep(
    private val httpClient: HttpClient,
    private val config: AppConfig,
    private val tokens: TokenProvider,
) : SignOutStep {
    /** Last: the other steps may still need a session the server accepts. */
    override val order: Int get() = Int.MAX_VALUE

    override suspend fun run() {
        if (!config.authEnabled) return
        val refreshToken = tokens.refreshToken() ?: return
        httpClient.post(config.identityUrl(IdentityPaths.LOGOUT)) {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(refreshToken))
        }
    }
}
