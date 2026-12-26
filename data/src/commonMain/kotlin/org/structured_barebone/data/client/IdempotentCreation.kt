package org.structured_barebone.data.client

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import kotlinx.coroutines.delay
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.Result
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** Sends the key of [IdempotentCreation] with a POST. */
fun HttpRequestBuilder.idempotencyKey(key: String) = header("Idempotency-Key", key)

/**
 * Lets the user press "create" again after a lost answer without creating a second record: the same content is sent
 * with the same key until the server has given a definite answer, and the server carries out a key only once.
 *
 * A view model keeps one instance per form, so the key survives a configuration change. It is for the main thread and
 * is not stored: after the process has ended, the server cannot recognize the repetition.
 *
 * @param waitLimit how long one call waits in total for an earlier attempt the server is still working on.
 */
class IdempotentCreation(private val waitLimit: Duration = 30.seconds) {
    private class Intent(val content: Any, val key: String)

    private var intent: Intent? = null

    /**
     * Runs [create] with the key that belongs to [content].
     *
     * @param content everything the request sends, as a value with `equals`; other content gets a new key.
     */
    suspend fun <T> run(content: Any, create: suspend (key: String) -> Result<T>): Result<T> {
        val current = intent?.takeIf { it.content == content }
            ?: Intent(content, Uuid.random().toString()).also { intent = it }
        var waited = Duration.ZERO
        while (true) {
            val result = create(current.key)
            val pause = (result as? Result.Error)?.error?.pauseWhileInProgress()
            if (pause == null || waited + pause > waitLimit) {
                if (result.isDefinite() && intent === current) intent = null
                return result
            }
            delay(pause)
            waited += pause
        }
    }

    private fun AppError.pauseWhileInProgress(): Duration? =
        if (code == ErrorCodes.IDEMPOTENCY_IN_PROGRESS) (retryAfterSeconds ?: 1).coerceAtLeast(1).seconds else null

    /** The server repeats its stored answer for a known key, so after a definite one the next attempt needs a new key. */
    private fun Result<*>.isDefinite(): Boolean = when (this) {
        is Result.Success -> true
        is Result.Error -> error.status in 400..499 && error.status !in UNDECIDED && error.code != ErrorCodes.IDEMPOTENCY_IN_PROGRESS
    }

    private companion object {
        /** Sent before the request reached the creation, so they say nothing about an earlier attempt. */
        val UNDECIDED = setOf(401, 408, 425, 426, 429)
    }
}
