package org.structured_barebone.data.client

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * One server call of the sign-out checklist, for example telling the server to forget this device. Steps run only when
 * the user signs out, while the session is still valid. Local clean-up does not belong here: it must also happen when a
 * session expires, see [SessionHooks.sessionEnded].
 */
fun interface SignOutStep {
    suspend fun run()

    /** Steps run in ascending order, one after the other. The base's own server sign-out is always the last. */
    val order: Int get() = 0
}

/**
 * Signs the user out. Steps run first, in order, while the tokens still exist (server calls need them); a
 * step that fails or exceeds [stepTimeoutMillis] is skipped so an offline device is never stuck, and the rest are
 * skipped when the session ends on the way. The tokens are cleared last and always, even when the caller is cancelled.
 * When the app is closed before that, it starts signed out all the same.
 */
class SessionCleaner(
    private val tokens: TokenProvider,
    private val steps: List<SignOutStep> = emptyList(),
    private val stepTimeoutMillis: Long = DEFAULT_STEP_TIMEOUT_MILLIS,
) {
    suspend fun signOut() {
        val session = tokens.sessionId.value ?: return
        try {
            tokens.beginSignOut(session)
            for (step in steps.sortedBy { it.order }) {
                if (tokens.sessionId.value != session) break
                runIsolated("Sign-out step", stepTimeoutMillis) { step.run() }
            }
        } finally {
            withContext(NonCancellable) { tokens.clear(session) }
        }
    }

    companion object {
        const val DEFAULT_STEP_TIMEOUT_MILLIS = 5_000L
    }
}
