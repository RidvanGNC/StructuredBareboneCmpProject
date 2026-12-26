package org.structured_barebone.data.client

import io.ktor.client.HttpClient
import io.ktor.client.call.HttpClientCall
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.util.AttributeKey

/**
 * Sends the session token to the API and renews it when the server asks for that.
 *
 * It replaces Ktor's `Auth` plugin, which keeps its own copy of the token (still used after a sign-out) and answers
 * the 401 challenge of any server with it. Here the token is read for every request, goes only to addresses below
 * [ApiRoot], and a request never leaves with the token of a later session than the one it was started in.
 */
internal fun sessionAuth(
    tokens: TokenProvider,
    api: ApiRoot,
    refresher: (HttpClient) -> TokenRefresher,
) = createClientPlugin("SessionAuth") {
    val tokenRefresher = refresher(client)

    onRequest { request, _ ->
        tokens.sessionId.value?.let { request.attributes.put(SessionIdKey, it) }
    }

    // Runs for every attempt: retries and redirects pass here again, each checked by its own address.
    on(Send) { request ->
        val used = tokens.tokens()?.takeIf { it.sessionId == request.attributes.getOrNull(SessionIdKey) }
        if (used == null || !api.covers(request.url)) return@on proceed(request)

        val call = proceedWithToken(request, used)
        if (!call.asksForNewToken()) return@on call
        val renewed = tokenRefresher.refresh(used) ?: return@on call
        proceedWithToken(request, renewed)
    }
}

private val SessionIdKey = AttributeKey<Long>("SessionId")

/** The header is on the request only while it is sent, so nothing that copies the request later can carry it on. */
private suspend fun Send.Sender.proceedWithToken(request: HttpRequestBuilder, tokens: SessionTokens): HttpClientCall {
    request.headers[HttpHeaders.Authorization] = "Bearer ${tokens.accessToken}"
    try {
        return proceed(request)
    } finally {
        request.headers.remove(HttpHeaders.Authorization)
    }
}

private fun HttpClientCall.asksForNewToken(): Boolean =
    response.status == HttpStatusCode.Unauthorized &&
        response.headers.getAll(HttpHeaders.WWWAuthenticate).orEmpty().any { it.contains("Bearer", ignoreCase = true) }

/** The only addresses that may see the session token: scheme, host, port and path of the configured API root. */
internal class ApiRoot(baseUrl: String) {
    private val root = Url(baseUrl)
    private val path = root.encodedPath.trimEnd('/')

    fun covers(address: URLBuilder): Boolean {
        val url = address.build()
        return url.protocol == root.protocol &&
            url.host.equals(root.host, ignoreCase = true) &&
            url.port == root.port &&
            (url.encodedPath == path || url.encodedPath.startsWith("$path/")) &&
            address.pathSegments.none { it == ".." }
    }
}
