package org.structured_barebone.data.client

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The token pair of one session, read together so that it never mixes two sessions. */
class SessionTokens(val sessionId: Long, val accessToken: String, val refreshToken: String)

/** Source of the session tokens used by the HTTP client. Persistence and encryption belong to the implementation. */
interface TokenProvider {
    /**
     * Identifies the current session, null while signed out. Every sign-in gets a new id, a refresh keeps it. It turns
     * null when the session ends for any reason, for example because the server rejected the refresh token.
     */
    val sessionId: StateFlow<Long?>

    /** The [sessionId] the next sign-in will get. */
    val nextSessionId: Long

    val isLoggedIn: Boolean get() = sessionId.value != null

    suspend fun tokens(): SessionTokens?
    suspend fun accessToken(): String? = tokens()?.accessToken
    suspend fun refreshToken(): String? = tokens()?.refreshToken

    /** Starts a new session with the token pair of a sign-in. */
    suspend fun save(accessToken: String, refreshToken: String)

    /** Replaces the token pair of a running session. Returns false and changes nothing when that session is over. */
    suspend fun renew(tokens: SessionTokens): Boolean

    /**
     * The user signs out of the session [sessionId], and its tokens are needed for a moment longer. From now on a restart
     * of the app does not restore it; in this process it goes on until [clear].
     */
    suspend fun beginSignOut(sessionId: Long)

    /** Ends the session; with a [sessionId] only when that session is still the current one. */
    suspend fun clear(sessionId: Long? = null)
}

/** Keeps tokens in memory only. For sample accounts, tests and short-lived tools; never use it for a real session. */
class InMemoryTokenProvider(accessToken: String? = null, refreshToken: String? = null) : TokenProvider {
    private var lastSessionId = 0L
    private var current: SessionTokens? = null
    private val mutableSessionId = MutableStateFlow<Long?>(null)

    override val sessionId: StateFlow<Long?> = mutableSessionId.asStateFlow()
    override val nextSessionId: Long get() = lastSessionId + 1

    init {
        if (accessToken != null && refreshToken != null) open(accessToken, refreshToken)
    }

    override suspend fun tokens(): SessionTokens? = current

    override suspend fun save(accessToken: String, refreshToken: String) = open(accessToken, refreshToken)

    override suspend fun renew(tokens: SessionTokens): Boolean {
        if (tokens.sessionId != current?.sessionId) return false
        current = tokens
        return true
    }

    /** A restart restores nothing anyway. */
    override suspend fun beginSignOut(sessionId: Long) = Unit

    override suspend fun clear(sessionId: Long?) {
        if (sessionId != null && sessionId != current?.sessionId) return
        current = null
        mutableSessionId.value = null
    }

    private fun open(accessToken: String, refreshToken: String) {
        current = SessionTokens(++lastSessionId, accessToken, refreshToken)
        mutableSessionId.value = lastSessionId
    }
}
