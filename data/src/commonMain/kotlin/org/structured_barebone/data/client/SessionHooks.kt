package org.structured_barebone.data.client

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** What the rest of the app does at the moments [SessionManager] announces. Implementations isolate their failures. */
interface SessionHooks {
    /** Once per process. */
    suspend fun startup() {}

    /** Once per session, after [startup]; cancelled when the session ends. */
    suspend fun signedIn() {}

    /**
     * Once per session, however it ended: sign-out, expiry or a rejected refresh. The tokens are already gone, so this
     * is for local clean-up only. The next user gets in after it has returned.
     */
    suspend fun sessionEnded() {}
}

/** Runs one hook or step: a failure or a timeout is logged and reaches neither the caller nor the next one. */
suspend fun runIsolated(name: String, timeoutMillis: Long? = null, block: suspend () -> Unit) {
    try {
        withTimeout(timeoutMillis?.milliseconds ?: Duration.INFINITE) { block() }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        AppLog.d("$name failed: ${e::class.simpleName}")
    }
}
