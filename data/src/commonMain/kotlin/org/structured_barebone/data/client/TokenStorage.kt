package org.structured_barebone.data.client

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.structured_barebone.data.domain.SecureKeyStore

/**
 * Persists the session tokens. The tokens live in the [SecureKeyStore]; `Settings` only holds the
 * non-secret "a session exists" flag and the session number, so [sessionId] is correct before the first token read.
 *
 * The tokens are read once and then kept in memory, so only one process at a time may use a store. Android and iOS see to
 * that themselves, the desktop app with a lock (`SingleWindow` in `:desktopApp`).
 *
 * When the flag says "signed in" but the secure store cannot return the tokens (for example a device backup
 * restored on another device), the session is treated as ended and the user signs in again.
 */
class TokenStorage(
    private val settings: Settings,
    private val secureKeyStore: SecureKeyStore,
) : TokenProvider {
    @Serializable
    private class StoredTokens(val access: String, val refresh: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var cached: SessionTokens? = null
    private var loaded = false

    private val hasStoredSession = settings.getBoolean(HAS_SESSION_KEY, false)

    // Kept across restarts: a later session must never repeat the number of an earlier one.
    private var lastSessionId = settings.getLong(SESSION_ID_KEY, if (hasStoredSession) 1 else 0)

    private val mutableSessionId = MutableStateFlow(lastSessionId.takeIf { hasStoredSession })

    override val sessionId: StateFlow<Long?> = mutableSessionId.asStateFlow()
    override val nextSessionId: Long get() = lastSessionId + 1

    override suspend fun tokens(): SessionTokens? = mutex.withLock {
        val id = mutableSessionId.value ?: return@withLock null
        if (!loaded) {
            cached = load()?.let { SessionTokens(id, it.access, it.refresh) }
            loaded = true
            if (cached == null) forget()
        }
        cached
    }

    override suspend fun save(accessToken: String, refreshToken: String) {
        mutex.withLock {
            store(accessToken, refreshToken)
            val id = lastSessionId + 1
            settings.putLong(SESSION_ID_KEY, id)
            settings.putBoolean(HAS_SESSION_KEY, true)
            cached = SessionTokens(id, accessToken, refreshToken)
            loaded = true
            mutableSessionId.value = id
            // Last: while nobody is signed in, nextSessionId must stay the number this session gets.
            lastSessionId = id
        }
    }

    override suspend fun renew(tokens: SessionTokens): Boolean = mutex.withLock {
        if (tokens.sessionId != mutableSessionId.value) return@withLock false
        // The server has already replaced the old pair, so the new one is used even when it cannot be stored.
        cached = tokens
        loaded = true
        bestEffort("Storing the renewed tokens") { store(tokens.accessToken, tokens.refreshToken) }
        true
    }

    override suspend fun beginSignOut(sessionId: Long) {
        mutex.withLock { if (sessionId == mutableSessionId.value) forgetStored() }
    }

    override suspend fun clear(sessionId: Long?) {
        mutex.withLock {
            if (sessionId != null && sessionId != mutableSessionId.value) return@withLock
            forget()
            // Without the flag a leftover entry is never read again.
            bestEffort("Deleting the stored tokens") { secureKeyStore.clear(SECURE_KEY) }
        }
    }

    private fun forget() {
        forgetStored()
        cached = null
        loaded = true
        mutableSessionId.value = null
    }

    /** The flag is read only when the app starts, so the session of this process goes on. */
    private fun forgetStored() {
        // A session stored by a version without this number has none yet.
        settings.putLong(SESSION_ID_KEY, lastSessionId)
        settings.remove(HAS_SESSION_KEY)
    }

    private suspend fun store(accessToken: String, refreshToken: String) {
        val stored = StoredTokens(accessToken, refreshToken)
        secureKeyStore.save(SECURE_KEY, json.encodeToString(StoredTokens.serializer(), stored).encodeToByteArray())
    }

    private suspend fun load(): StoredTokens? = secureKeyStore.load(SECURE_KEY)?.let {
        try {
            json.decodeFromString(StoredTokens.serializer(), it.decodeToString())
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun bestEffort(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w("$what failed", e)
        }
    }

    private companion object {
        const val SECURE_KEY = "session"
        const val HAS_SESSION_KEY = "has_session"
        const val SESSION_ID_KEY = "session_id"
    }
}
