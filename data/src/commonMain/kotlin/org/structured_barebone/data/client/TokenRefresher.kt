package org.structured_barebone.data.client

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.structured_barebone.data.model.ServerException

/** The refresh could not be done now; the session continues. [reason] is what the caller of the request gets. */
internal class RefreshFailedException(val reason: Throwable) : Exception(reason)

/**
 * Gets a new token pair with [method]. Refresh tokens are usually single use, so a session has at most one exchange at
 * a time and parallel requests share it. The exchange runs in [scope], not in the request that needed it: once sent, it
 * finishes and stores its answer even when the screen is gone. Only an explicit rejection ends the session.
 *
 * @param client a client WITHOUT the session token: a 401 on the refresh call must not trigger another refresh.
 */
internal class TokenRefresher(
    private val tokens: TokenProvider,
    private val method: SessionMethod,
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
            ?: Result.failure(HttpRequestTimeoutException("token refresh", HttpDefaults.REFRESH_WAIT_MS))
        return result.getOrElse { throw RefreshFailedException(it) }
    }

    private suspend fun exchange(refused: SessionTokens): SessionTokens? {
        val current = tokens.tokens()?.takeIf { it.sessionId == refused.sessionId } ?: return null
        // Another request has already renewed the pair.
        if (current.accessToken != refused.accessToken) return current

        val pair = try {
            method.refresh(plainClient, current.refreshToken)
        } catch (e: ServerException) {
            if (e.status == STATUS_UPGRADE_REQUIRED) updateGate?.markRequired()
            if (!method.isRejection(e)) throw e
            tokens.clear(current.sessionId)
            return null
        }
        val renewed = SessionTokens(current.sessionId, pair.accessToken, pair.refreshToken)
        return renewed.takeIf { tokens.renew(it) }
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
