package org.structured_barebone.cmp_project

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.io.IOException
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.LanguageRepository
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.shared.model.AppLanguage
import java.io.File
import java.util.Collections
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** The app shell while the server does not answer or cannot be reached. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ConnectionTest {
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val phone = RecreatableHost()
    private val originalLocale = Locale.getDefault()

    /** The server is silent until this is complete; then it knows no session any more. */
    private val answer = CompletableDeferred<Unit>()

    @Volatile
    private var reachable = false
    private val engine = MockEngine { request ->
        val path = request.url.encodedPath
        requests += path
        if (path == "/health/live") {
            if (reachable) respond("{}") else throw IOException("no route")
        } else {
            answer.await()
            respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
        }
    }

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() {
        phone.viewModelStore.clear()
        stopKoin()
        Dispatchers.resetMain()
        Locale.setDefault(originalLocale)
    }

    private fun DesktopComposeUiTest.open(config: AppConfig, signedIn: Boolean = false) {
        val secureStore = InMemorySecureKeyStore()
        startApp(config, AppFeatures(baseFeature)) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<SecureKeyStore> { secureStore }
                    single<HttpClient> {
                        createHttpClient(engine, HttpClientOptions(get(), config.apiBaseUrl, AccountSessionMethod(config), maxRetries = 0))
                    }
                },
            )
        }
        if (signedIn) runBlocking { KoinPlatform.getKoin().get<TokenProvider>().save("access", "refresh") }
        setContent { phone.Content { App() } }
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.shot(name: String) =
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() })

    @Test
    fun the_app_opens_without_the_server_and_a_late_refusal_signs_the_user_out() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig("https://api.test", sessionCheckWaitMillis = 300), signedIn = true)
        waitForText("Operations Workspace")

        answer.complete(Unit)

        waitForText("Your session has expired. Please sign in again.")
        waitForText("Email")
        onAllNodesWithText("Operations Workspace").assertCountEquals(0)
    }

    @Test
    fun the_user_can_sign_out_while_the_server_is_silent() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig("https://api.test", sessionCheckWaitMillis = 300), signedIn = true)
        waitForText("Operations Workspace")
        onNode(hasText("Profile") and hasClickAction()).performClick()
        waitForText("Appearance")
        shot("profile-silent-server")

        onNode(hasText("Sign out") and hasClickAction()).performClick()
        waitForText("Sign out?")
        onAllNodesWithText("Sign out").run { this[fetchSemanticsNodes().size - 1] }.performClick()
        answer.complete(Unit)

        waitForText("Email")
        onAllNodesWithText("Your session has expired. Please sign in again.").assertCountEquals(0)
    }

    @Test
    fun the_notice_shows_while_the_server_is_unreachable() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig("https://api.test", accountMode = AccountMode.NONE, offlineNotice = true))
        waitForText("The server cannot be reached.")
        waitForText("Operations Workspace")
        shot("offline-notice")

        reachable = true
        onNodeWithText("Try again").performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("The server cannot be reached.").fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Operations Workspace").assertExists()
    }

    @Test
    fun the_notice_speaks_turkish() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig("https://api.test", offlineNotice = true))
        runOnIdle { KoinPlatform.getKoin().get<LanguageRepository>().select(AppLanguage.TURKISH) }
        waitForText("Sunucuya ulaşılamıyor.")
        shot("offline-notice-sign-in-tr")
    }

    @Test
    fun by_default_nothing_asks_for_the_connection() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig("https://api.test", accountMode = AccountMode.NONE))
        waitForText("Operations Workspace")
        waitForIdle()

        onAllNodesWithText("The server cannot be reached.").assertCountEquals(0)
        assertTrue(requests.isEmpty(), "$requests")
    }
}
