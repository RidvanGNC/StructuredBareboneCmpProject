package org.structured_barebone.data.client

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.MessageSeverity

/** Where the app is in the sign-in lifecycle; the app shell shows the matching content. */
enum class SessionState {
    /** A stored session is being checked, the previous one cleaned up, or the guest setting loaded. */
    CHECKING,

    /** Nobody is signed in and there is nothing to see without an account. */
    SIGNED_OUT,

    /** Nobody is signed in and the app opens anyway: [AccountMode.OPTIONAL] and the server lets guests in ([GuestAccess]). */
    GUEST,

    /** A user is signed in, or the app has no accounts. */
    SIGNED_IN,
}

/**
 * What the app shell needs to know about the session.
 *
 * @property scopeId owner of the open screens and their data. The shell drops the back stack, the view models and the
 * saved state when it changes and keeps them while it stays the same. A guest has the scope of the session that signing
 * in would open, so the pages stay when the guest signs in and go when a user signs out.
 */
data class Session(val state: SessionState, val scopeId: Long?)

/**
 * The life of the session in this process, independent of screens: it checks a stored session once at start, loads the
 * [CurrentUser] of every session, announces the moments of [SessionHooks], and signs out. There is one instance per
 * process and it outlives every activity.
 *
 * Without accounts there is no sign-in and the state is always [SessionState.SIGNED_IN]. With them, a
 * failure to reach the server keeps a stored session (offline use); only a rejected session ends. A session that ends
 * without the user asking posts a message for the sign-in screen.
 *
 * @param guests what a guest may see; without it nobody gets in as a guest.
 */
class SessionManager(
    private val config: AppConfig,
    private val tokens: TokenProvider,
    private val user: CurrentUser,
    private val cleaner: SessionCleaner,
    private val hooks: SessionHooks,
    private val messages: AppMessages,
    private val scope: CoroutineScope,
    private val guests: GuestAccess? = null,
) {
    /**
     * Whose screens may be shown: a checked session or [NOBODY]. Null from the end of a session until everything of it is
     * cleaned up and the guest setting is known.
     */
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
        !config.authEnabled -> Session(SessionState.SIGNED_IN, NO_USER_SCOPE)
        // After NOBODY there is nothing left to clean up, and the pages of a guest must not disappear in between.
        current != null -> Session(if (open == current || open == NOBODY) SessionState.SIGNED_IN else SessionState.CHECKING, current)
        config.accounts == AccountMode.REQUIRED -> Session(SessionState.SIGNED_OUT, null)
        open != NOBODY -> Session(SessionState.CHECKING, tokens.nextSessionId)
        guests?.setting?.value?.enabled == true -> Session(SessionState.GUEST, tokens.nextSessionId)
        else -> Session(SessionState.SIGNED_OUT, null)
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
        var loading: List<Job> = emptyList()
        tokens.sessionId.collect { id ->
            current?.let { ended ->
                // It may name data of the user who is leaving.
                messages.dismiss()
                openSession.value = null
                loading.forEach(Job::cancel)
                user.follow(null)
                if (id == null && ended != signedOutByUser) {
                    messages.post(EXPIRED)
                }
                signedIn?.cancel()
                // It may still be writing what the clean-up is about to delete.
                runIsolated("Waiting for the signed-in hooks", HOOK_STOP_TIMEOUT_MILLIS) { signedIn?.join() }
                hooks.sessionEnded()
            }
            current = id
            if (id == null) {
                guests?.load()
                openSession.value = NOBODY
                return@collect
            }
            user.follow(id)
            // Its advice has been followed.
            if (messages.current.value == EXPIRED) messages.dismiss()
            val profile = scope.launch { user.load() }
            // Signing in takes nothing away, so a user without the permission still sees what guests see.
            val guestSetting = scope.launch { if (id == restored) guests?.load() }
            loading = listOf(profile, guestSetting)
            // Lets the server refuse a stored session before its screens are shown. A rejected refresh token or a deleted
            // account has ended the session by then; any other failure is temporary. A server that does not answer keeps
            // nobody out: the check goes on behind the open app. The guest setting can decide the start page, and another
            // start page would reset the restored pages.
            if (id == restored) withTimeoutOrNull(config.sessionCheckWaitMillis) {
                user.state.first { !it.loading }
                guestSetting.join()
            }
            if (tokens.sessionId.value == id) {
                openSession.value = id
                signedIn = launchSignedIn(startup)
            }
        }
    }

    private companion object {
        /** Session numbers start at 1. */
        const val NOBODY = 0L
        const val NO_USER_SCOPE = 0L
        const val HOOK_STOP_TIMEOUT_MILLIS = 5_000L
        val EXPIRED = AppMessage(MessageSeverity.INFO, AppError(ErrorKind.UNAUTHORIZED, code = ErrorCodes.SESSION_EXPIRED))
    }
}
