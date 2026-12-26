package org.structured_barebone.data.client

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.fromHttpToGmtDate
import io.ktor.util.date.GMTDate
import io.ktor.util.network.UnresolvedAddressException
import kotlinx.io.IOException
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind

fun errorKindForStatus(status: Int): ErrorKind = when (status) {
    400, 422 -> ErrorKind.VALIDATION
    401 -> ErrorKind.UNAUTHORIZED
    403 -> ErrorKind.FORBIDDEN
    404 -> ErrorKind.NOT_FOUND
    408, 504 -> ErrorKind.TIMEOUT
    409 -> ErrorKind.CONFLICT
    412 -> ErrorKind.VERSION_CONFLICT
    426 -> ErrorKind.UPDATE_REQUIRED
    // The app forgot to send the version (see ifMatch). Nobody changed the record, and loading it again does not help.
    428 -> ErrorKind.UNEXPECTED
    429 -> ErrorKind.RATE_LIMITED
    in 500..599 -> ErrorKind.SERVER
    else -> ErrorKind.UNEXPECTED
}

/** Every failure of a request as data. The text of an exception is technical and is left out. */
fun Throwable.toAppError(): AppError = when {
    this is ServerException -> AppError(
        kind = when (problem?.code) {
            ErrorCodes.CONCURRENCY_CONFLICT -> ErrorKind.VERSION_CONFLICT
            ErrorCodes.IDEMPOTENCY_IN_PROGRESS -> ErrorKind.TIMEOUT
            else -> errorKindForStatus(status)
        },
        code = problem?.code,
        status = status,
        traceId = problem?.traceId,
        detail = problem?.detail ?: problem?.title,
        fieldErrors = problem?.errors.orEmpty(),
        retryAfterSeconds = retryAfterSeconds,
    )
    this is SocketTimeoutException || this is HttpRequestTimeoutException -> AppError(ErrorKind.TIMEOUT)
    isNetworkFailure() -> AppError(ErrorKind.NETWORK_UNREACHABLE)
    else -> AppError(ErrorKind.UNEXPECTED, detail = this::class.simpleName)
}

/** True when no answer arrived. An unknown host name is an exception of its own in the CIO engine (desktop). */
internal fun Throwable.isNetworkFailure(): Boolean =
    this is IOException || this is UnresolvedAddressException || this is ConnectTimeoutException ||
        this is SocketTimeoutException || this is HttpRequestTimeoutException

/** Reads a `Retry-After` header: a number of seconds or an HTTP date. Null when there is none or it is unreadable. */
internal fun parseRetryAfter(header: String?, nowMillis: Long = GMTDate().timestamp): Long? {
    val value = header?.trim() ?: return null
    value.toLongOrNull()?.let { seconds -> return seconds.takeIf { it >= 0 } }
    val date = runCatching { value.fromHttpToGmtDate() }.getOrNull() ?: return null
    return ((date.timestamp - nowMillis + 999) / 1000).coerceAtLeast(0)
}
