package org.structured_barebone.data.client

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.Result

/** Where the app is in the sign-in lifecycle; the app shell shows the matching content. */
enum class SessionState { CHECKING, SIGNED_OUT, SIGNED_IN }

/**
 * What the app shell needs to know about the session.
 *
 * @property scopeId owner of the open screens and their data. The shell drops the back stack, the view models and the
 * saved state when it changes and keeps them while it stays the same.
 */
data class Session(val state: SessionState, val scopeId: Long?)

/**
 * The life of the session in this process, independent of screens: it checks a stored session once at start, announces
 * the moments of [SessionHooks], and signs out. There is one instance per process and it outlives every activity.
 *
 * Without a configured backend there is no sign-in and the state is always [SessionState.SIGNED_IN]. With one, a
 * failure to reach the server keeps a stored session (offline use); only a rejected session ends. A session that ends
 * without the user asking posts a message for the sign-in screen.
 */
class SessionManager(
    private val config: AppConfig,
    private val tokens: TokenProvider,
    private val authRepository: AuthRepository,
    private val cleaner: SessionCleaner,
    private val hooks: SessionHooks,
    private val messages: AppMessages,
    private val scope: CoroutineScope,
) {
    /** The session whose screens may be shown: checked, and everything of the previous one cleaned up. */
    private val openSession = MutableStateFlow<Long?>(null)
    private var started = false
    private var signedOutByUser: Long? = null

    val session: StateFlow<Session> = combine(tokens.sessionId, openSession, ::describe)
        .stateIn(scope, SharingStarted.Eagerly, describe(tokens.sessionId.value, openSession.value))

    /** Starts the life cycle; further calls do nothing, so every new app shell may call it. Main thread only. */
    fun start() {
        if (started) return
        started = true
        val startup = scope.launch { hooks.startup() }
        if (config.authEnabled) scope.launch { followSessions(startup) } else launchSignedIn(startup)
    }

    fun signOut() {
        val current = tokens.sessionId.value ?: return
        if (signedOutByUser == current) return
        signedOutByUser = current
        scope.launch { cleaner.signOut() }
    }

    fun close() = scope.cancel()

    private fun describe(current: Long?, open: Long?): Session = when {
        !config.authEnabled -> Session(SessionState.SIGNED_IN, LOCAL_SCOPE)
        current == null -> Session(SessionState.SIGNED_OUT, null)
        current == open -> Session(SessionState.SIGNED_IN, current)
        else -> Session(SessionState.CHECKING, current)
    }

    private fun launchSignedIn(startup: Job): Job = scope.launch {
        startup.join()
        hooks.signedIn()
    }

    /** One session after the other: the next one opens only after the clean-up of the previous one. */
    private suspend fun followSessions(startup: Job) {
        val restored = tokens.sessionId.value
        var current: Long? = null
        var signedIn: Job? = null
        tokens.sessionId.collect { id ->
            current?.let { ended ->
                // It may name data of the user who is leaving.
                messages.dismiss()
                openSession.value = null
                if (id == null && ended != signedOutByUser) {
                    messages.post(AppMessage(MessageSeverity.INFO, AppError(ErrorKind.UNAUTHORIZED)))
                }
                signedIn?.cancel()
                // It may still be writing what the clean-up is about to delete.
                runIsolated("Waiting for the signed-in hooks", HOOK_STOP_TIMEOUT_MILLIS) { signedIn?.join() }
                hooks.sessionEnded()
            }
            current = id
            if (id == null) return@collect
            if (id == restored) checkRestored(id)
            if (tokens.sessionId.value == id) {
                openSession.value = id
                signedIn = launchSignedIn(startup)
            }
        }
    }

    /**
     * Lets the server refuse a stored session before its screens are shown. A rejected refresh token has already ended
     * the session when the call returns; any other failure is temporary, except that the account is gone.
     */
    private suspend fun checkRestored(id: Long) {
        val result = authRepository.profile()
        if (result is Result.Error && result.error.code == ErrorCodes.USER_NOT_FOUND) tokens.clear(id)
    }

    private companion object {
        const val LOCAL_SCOPE = 0L
        const val HOOK_STOP_TIMEOUT_MILLIS = 5_000L
    }
}
