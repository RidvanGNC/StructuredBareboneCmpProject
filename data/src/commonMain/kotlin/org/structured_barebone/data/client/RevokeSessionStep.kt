package org.structured_barebone.data.client

import io.ktor.client.HttpClient

/** Sign-out step that ends this device's session on the server; see [SessionMethod.revoke]. */
class RevokeSessionStep(
    private val httpClient: HttpClient,
    private val method: SessionMethod,
    private val tokens: TokenProvider,
) : SignOutStep {
    /** Last: the other steps may still need a session the server accepts. */
    override val order: Int get() = Int.MAX_VALUE

    override suspend fun run() {
        method.revoke(httpClient, tokens.refreshToken() ?: return)
    }
}
