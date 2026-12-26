package org.structured_barebone.data.implementation

import kotlinx.coroutines.CancellationException
import org.structured_barebone.data.client.AppLog
import org.structured_barebone.data.client.toAppError
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result

abstract class BaseRepository {
    /**
     * Runs a network call and turns every known failure into [Result.Error]. Failures carry data only
     * (kind, code, trace id); the UI chooses the localized text. Cancellation is never an error.
     */
    protected suspend inline fun <T> safeCall(crossinline block: suspend () -> T): Result<T> {
        return try {
            Result.Success(block())
        } catch (e: CancellationException) {
            // Leaving a screen cancels the request; that is not an error and must keep propagating.
            throw e
        } catch (e: Exception) {
            Result.Error(e.toLoggedError())
        }
    }
}

/** Expected failures are the user's business and only of interest while debugging; the others need a look. */
@PublishedApi
internal fun Exception.toLoggedError(): AppError = toAppError().also { error ->
    when (error.kind) {
        ErrorKind.UNEXPECTED -> AppLog.e("Request failed", this)
        ErrorKind.SERVER -> AppLog.w("Request failed", this)
        else -> AppLog.d("Request failed: ${if (this is ServerException) message else this::class.simpleName}")
    }
}
