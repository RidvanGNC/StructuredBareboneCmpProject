package org.structured_barebone.cmp_project

import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.koin.core.module.Module
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.IdentityPaths
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.SessionState
import org.structured_barebone.data.client.SignOutStep
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.TokenStorage
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.domain.LanguageRepository
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.shared.model.AppLanguage
import org.structured_barebone.shared.model.AppMessages
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Hooks and sign-out steps of feature modules, driven through the real start-up ([startApp]) and the real
 * app shell; only the network, the preferences and the secure store are replaced.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SessionLifecycleTest {
    private val events: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val phone = RecreatableHost()

    private val config = AppConfig("https://api.test")

    /** Answers every address. `rejected` makes access and refresh tokens invalid; `refreshStatus` is for the refresh only. */
    private var rejected = false
    private var refreshStatus = HttpStatusCode.Unauthorized
    private val engine = MockEngine { request ->
        val path = request.url.encodedPath
        if (path.endsWith("/logout")) events += "server:logout"
        if (rejected && path.endsWith("/refresh")) respond("", refreshStatus)
        else if (rejected) respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
        else respond("""{"id":"u1","email":"user@example.test"}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    private val settings = MapSettings()
    private val secureStore = InMemorySecureKeyStore()

    private fun start(modules: List<FeatureModule> = emptyList()) = startApp(config, AppFeatures(baseFeature, modules.map { AppFeature(it) })) {
        modules(
            module {
                single<Settings> { settings }
                single<SecureKeyStore> { secureStore }
                single<HttpClient> { createHttpClient(engine, httpOptions(get())) }
            },
        )
    }

    private fun httpOptions(tokens: TokenProvider) =
        HttpClientOptions(tokens, config.apiBaseUrl, config.identityUrl(IdentityPaths.REFRESH), maxRetries = 0)

    private fun DesktopComposeUiTest.show() = setContent { phone.Content { App() } }

    private val tokens: TokenProvider get() = KoinPlatform.getKoin().get()

    private fun signIn() = runBlocking { tokens.save("access", "refresh") }

    /** Signs out and waits for the hooks of all [features] installed features. */
    private fun DesktopComposeUiTest.signOut(features: Int = 1) {
        runOnIdle { KoinPlatform.getKoin().get<SessionManager>().signOut() }
        waitUntil(timeoutMillis = 5_000) { events.count { it.endsWith("session-ended") } == features }
        waitForIdle()
    }

    private fun feature(id: String, koinModules: List<Module> = emptyList()) = FeatureModule(
        id = id,
        version = "1.0.0",
        koinModules = koinModules,
        onStartup = { events += "$id:startup" },
        onSignedIn = { events += "$id:signed-in" },
        onSessionEnded = { events += "$id:session-ended" },
    )

    @BeforeTest
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun tearDown() {
        phone.viewModelStore.clear()
        stopKoin()
        Dispatchers.resetMain()
    }

    @Test
    fun a_step_added_by_a_feature_runs_together_with_the_server_sign_out() = runDesktopComposeUiTest {
        val step = module { factory<SignOutStep> { SignOutStep { events += "push:unregister" } } }
        start(listOf(feature("push", listOf(step))))
        show()
        signIn()
        waitForIdle()
        events.clear()

        signOut()

        assertEquals(listOf("push:unregister", "server:logout", "push:session-ended"), events.toList())
    }

    @Test
    fun steps_of_several_features_run_in_their_declared_order() = runDesktopComposeUiTest {
        fun stepModule(name: String, position: Int) = module {
            factory<SignOutStep>(named(name)) {
                object : SignOutStep {
                    override val order = position
                    override suspend fun run() {
                        events += name
                    }
                }
            }
        }
        start(listOf(feature("late", listOf(stepModule("late-step", 20))), feature("early", listOf(stepModule("early-step", 10)))))
        show()
        signIn()
        waitForIdle()
        events.clear()

        signOut(features = 2)

        assertEquals(
            listOf("early-step", "late-step", "server:logout", "late:session-ended", "early:session-ended"),
            events.toList(),
        )
    }

    @Test
    fun an_expired_session_is_cleaned_up_locally_without_calling_the_server() = runDesktopComposeUiTest {
        val step = module { factory<SignOutStep>(named("push")) { SignOutStep { events += "push:unregister" } } }
        start(listOf(feature("push", listOf(step))))
        show()
        signIn()
        waitForIdle()
        events.clear()

        rejected = true
        runBlocking { KoinPlatform.getKoin().get<AuthRepository>().profile() }

        assertTrue(!tokens.isLoggedIn)
        waitUntil { events.isNotEmpty() }
        assertEquals(listOf("push:session-ended"), events.toList())
    }

    @Test
    fun hooks_run_once_despite_language_changes_and_activity_recreation() = runDesktopComposeUiTest {
        start(listOf(feature("sync")))
        show()
        signIn()
        waitForIdle()

        runOnIdle { KoinPlatform.getKoin().get<LanguageRepository>().select(AppLanguage.TURKISH) }
        waitForIdle()
        runOnIdle { phone.recreate() }
        waitForIdle()

        assertEquals(listOf("sync:startup", "sync:signed-in"), events.toList())
    }

    @Test
    fun a_temporary_failure_at_start_keeps_a_stored_session_with_an_expired_token() = runDesktopComposeUiTest {
        for (status in listOf(HttpStatusCode.TooManyRequests, HttpStatusCode.InternalServerError, HttpStatusCode.ServiceUnavailable)) {
            refreshStatus = status
            startWithStoredSession()

            waitUntil(timeoutMillis = 5_000) { sessionState() != SessionState.CHECKING }

            assertEquals(SessionState.SIGNED_IN, sessionState(), "$status")
            assertEquals("refresh", runBlocking { tokens.refreshToken() }, "$status")
            stopKoin()
        }
    }

    @Test
    fun a_rejected_refresh_at_start_signs_out_with_a_message() = runDesktopComposeUiTest {
        startWithStoredSession()

        waitUntil(timeoutMillis = 5_000) { sessionState() == SessionState.SIGNED_OUT }

        waitUntil { KoinPlatform.getKoin().get<AppMessages>().current.value != null }
    }

    private fun startWithStoredSession() {
        runBlocking { TokenStorage(settings, secureStore).save("expired", "refresh") }
        rejected = true
        start()
        KoinPlatform.getKoin().get<SessionManager>().start()
    }

    private fun sessionState() = KoinPlatform.getKoin().get<SessionManager>().session.value.state

    @Test
    fun a_failing_hook_neither_stops_the_others_nor_the_app() = runDesktopComposeUiTest {
        val failing = FeatureModule("broken", "1.0.0", onStartup = { error("startup") }, onSignedIn = { error("signed in") }, onSessionEnded = { error("ended") })
        start(listOf(failing, feature("sync")))
        show()
        signIn()
        waitForIdle()
        signOut()

        assertEquals(listOf("sync:startup", "sync:signed-in", "server:logout", "sync:session-ended"), events.toList())
    }
}
