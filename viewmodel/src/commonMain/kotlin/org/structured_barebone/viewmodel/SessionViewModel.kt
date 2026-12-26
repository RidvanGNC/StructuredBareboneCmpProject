package org.structured_barebone.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import org.structured_barebone.data.client.Session
import org.structured_barebone.data.client.SessionManager

/** The session gate of the app shell. The session itself lives in [SessionManager], which outlives this view model. */
class SessionViewModel(private val sessionManager: SessionManager) : ViewModel() {
    val session: StateFlow<Session> = sessionManager.session

    init {
        sessionManager.start()
    }

    fun signOut() = sessionManager.signOut()
}
