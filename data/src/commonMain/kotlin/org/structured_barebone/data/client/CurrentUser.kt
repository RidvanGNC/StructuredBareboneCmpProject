package org.structured_barebone.data.client

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result

/**
 * What the app knows about the signed-in user.
 *
 * @property sessionId the session all of this belongs to; null while nobody is signed in.
 * @property profile null until the server has answered once.
 * @property loading true while the server is being asked.
 * @property error why the last request failed; a [profile] loaded before it stays.
 */
data class UserState(
    val sessionId: Long? = null,
    val profile: UserProfile? = null,
    val loading: Boolean = false,
    val error: AppError? = null,
)

/**
 * The one place that knows who is signed in. [SessionManager] loads it once per session and empties it when the session
 * ends, before anybody else gets in; screens observe [state] instead of asking the server themselves.
 *
 * @param scope lives as long as the process: a request finishes even when the screen that asked for it is gone.
 */
class CurrentUser(
    private val users: UserRepository,
    private val tokens: TokenProvider,
    private val scope: CoroutineScope,
) {
    private class Request(val sessionId: Long, val result: Deferred<Result<UserProfile>>)

    private val mutableState = MutableStateFlow(UserState())
    val state: StateFlow<UserState> = mutableState.asStateFlow()

    private val mutex = Mutex()
    private var running: Request? = null

    /**
     * Asks the server again, for example after an administrator changed the permissions; parallel calls share one
     * request. Returns null when nobody is signed in.
     */
    suspend fun refresh(): Result<UserProfile>? {
        val id = state.value.sessionId ?: return null
        val request = mutex.withLock {
            running?.takeIf { it.sessionId == id && it.result.isActive }
                ?: Request(id, scope.async { request(id) }).also { running = it }
        }
        return request.result.await()
    }

    fun close() = scope.cancel()

    /** Forgets everything about the previous session. */
    internal fun follow(sessionId: Long?) {
        mutableState.value = UserState(sessionId, loading = sessionId != null)
    }

    /** Loads the user of the session. While the server cannot answer it tries again, less and less often, for two hours. */
    internal suspend fun load() {
        var wait = FIRST_RETRY_MILLIS
        repeat(MAX_ATTEMPTS) {
            if (state.value.profile != null) return
            val error = (refresh() as? Result.Error)?.error ?: return
            if (error.kind !in TEMPORARY) return
            delay(wait)
            wait = (wait * 2).coerceAtMost(MAX_RETRY_MILLIS)
        }
    }

    private suspend fun request(id: Long): Result<UserProfile> {
        update(id) { copy(loading = true, error = null) }
        val result = users.profile()
        when (result) {
            // Session numbers are never reused: still the same one means that the answer is about its user.
            is Result.Success -> update(id) { if (tokens.sessionId.value == id) UserState(id, result.data) else copy(loading = false) }
            is Result.Error -> {
                if (result.error.code == ErrorCodes.USER_NOT_FOUND) tokens.clear(id)
                update(id) { copy(loading = false, error = result.error) }
            }
        }
        return result
    }

    private inline fun update(id: Long, change: UserState.() -> UserState) =
        mutableState.update { if (it.sessionId == id) it.change() else it }

    private companion object {
        const val FIRST_RETRY_MILLIS = 15_000L
        const val MAX_RETRY_MILLIS = 120_000L
        const val MAX_ATTEMPTS = 60
        val TEMPORARY = setOf(ErrorKind.NETWORK_UNREACHABLE, ErrorKind.TIMEOUT, ErrorKind.RATE_LIMITED, ErrorKind.SERVER)
    }
}
