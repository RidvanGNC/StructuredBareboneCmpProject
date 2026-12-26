package org.structured_barebone.packages.account.session

import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText

/**
 * Ends the session of this device after the server has ended it, through the normal sign-out with all its local
 * clean-up, and says why on the sign-in screen.
 */
internal class SessionFarewell(private val sessions: SessionManager, private val messages: AppMessages) {
    private var reason: AppMessage? = null

    /** @param code the text to show; its table is in the Koin module of the package. */
    fun signOut(code: String) {
        reason = AppMessage.success(code)
        sessions.signOut()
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
