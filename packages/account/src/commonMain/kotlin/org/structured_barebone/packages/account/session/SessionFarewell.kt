package org.structured_barebone.packages.account.session

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.Result

/**
 * Ends the session of this device after the server has ended it, through the normal sign-out with all its local
 * clean-up, and says why on the sign-in screen.
 */
internal class SessionFarewell(
    private val sessions: SessionManager,
    private val user: CurrentUser,
    private val messages: AppMessages,
) {
    private var reason: AppMessage? = null

    /**
     * Sends a [request] that ends the session on the server when it succeeds, and then signs out. The server does its work
     * even when the user leaves the page meanwhile, so that does not stop this either. A user who has signed in since then
     * is left alone.
     *
     * @param code the text to show; its table is in the Koin module of the package.
     */
    suspend fun signOutAfter(code: String, request: suspend () -> Result<Unit>): Result<Unit> = withContext(NonCancellable) {
        val session = user.state.value.sessionId
        request().also {
            if (it is Result.Success && user.state.value.sessionId == session) {
                reason = AppMessage.success(code)
                sessions.signOut()
            }
        }
    }

    /** The app takes every message away when a session ends, and calls this afterwards. */
    fun sessionEnded() {
        reason?.let(messages::post)
        reason = null
    }

    /** "You can sign in now" is out of date then. */
    fun signedIn() {
        reason = null
        if ((messages.current.value?.content as? CodedText)?.code in AccountTexts.BEFORE_SIGN_IN) messages.dismiss()
    }
}
