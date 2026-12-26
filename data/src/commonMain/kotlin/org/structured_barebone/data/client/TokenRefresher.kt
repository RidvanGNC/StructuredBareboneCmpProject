package org.structured_barebone.data.client

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.structured_barebone.data.model.RefreshRequest
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.data.model.TokenPair

/** The refresh could not be done now; the session continues. [reason] is what the caller of the request gets. */
internal class RefreshFailedException(val reason: Throwable) : Exception(reason)

/**
 * Exchanges the refresh token for a new pair. Refresh tokens are single use, so a session has at most one exchange at
 * a time and parallel requests share it. The exchange runs in [scope], not in the request that needed it: once sent, it
 * finishes and stores its answer even when the screen is gone. Only an explicit rejection ends the session.
 *
 * @param client a client WITHOUT the session token: a 401 on the refresh call must not trigger another refresh.
 */
internal class TokenRefresher(
    private val tokens: TokenProvider,
    private val refreshUrl: String,
    private val updateGate: UpdateGate?,
    private val scope: CoroutineScope,
    client: () -> HttpClient,
) {
    private class Exchange(val sessionId: Long, val result: Deferred<Result<SessionTokens?>>)

    private val plainClient by lazy(client)
    private val mutex = Mutex()
    private var running: Exchange? = null

    /**
     * Returns the tokens that replace the [refused] ones, or null when their session is over.
     *
     * @throws RefreshFailedException when the server could not be asked or had a temporary problem.
     */
    suspend fun refresh(refused: SessionTokens): SessionTokens? {
        val exchange = mutex.withLock {
            running?.takeIf { it.sessionId == refused.sessionId && it.result.isActive }
                ?: Exchange(refused.sessionId, scope.async { attempt { exchange(refused) } }).also { running = it }
        }
        val result = withTimeoutOrNull(HttpDefaults.REFRESH_WAIT_MS) { exchange.result.await() }
            ?: Result.failure(HttpRequestTimeoutException(refreshUrl, HttpDefaults.REFRESH_WAIT_MS))
        return result.getOrElse { throw RefreshFailedException(it) }
    }

    private suspend fun exchange(refused: SessionTokens): SessionTokens? {
        val current = tokens.tokens()?.takeIf { it.sessionId == refused.sessionId } ?: return null
        // Another request has already renewed the pair.
        if (current.accessToken != refused.accessToken) return current

        val response = plainClient.post(refreshUrl) {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(current.refreshToken))
        }
        if (response.status.isSuccess()) {
            val pair: TokenPair = response.body()
            val renewed = SessionTokens(current.sessionId, pair.accessToken, pair.refreshToken)
            return renewed.takeIf { tokens.renew(it) }
        }
        val error = ServerException(response.status.value, parseProblem(response.bodyAsText()))
        if (error.status == STATUS_UPGRADE_REQUIRED) updateGate?.markRequired()
        if (!error.rejectsRefreshToken()) throw error
        tokens.clear(current.sessionId)
        return null
    }

    /** A failure is a value here: thrown inside `async` it would cancel the client that owns [scope]. */
    private suspend fun attempt(block: suspend () -> SessionTokens?): Result<SessionTokens?> = try {
        Result.success(block())
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        AppLog.d("Token refresh failed: ${e::class.simpleName}")
        Result.failure(e)
    }
}

/**
 * True for a definite "no" to the refresh token. 401 is the documented answer. A 400 with an error code means that the
 * stored token can never be accepted; without a code it comes from something in between, such as a proxy.
 */
private fun ServerException.rejectsRefreshToken(): Boolean = status == 401 || status == 400 && problem?.code != null
