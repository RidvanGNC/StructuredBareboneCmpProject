package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.di.initKoin
import org.structured_barebone.ui.hasPermissions
import java.io.File
import java.util.Collections
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The shared user state through the real Koin modules and the real HTTP client against a fake server. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class UserStateTest {
    private val config = AppConfig("https://api.test")
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val phone = RecreatableHost()
    private val originalLocale = Locale.getDefault()

    @Volatile
    private var permissions = """["notes.note.read"]"""
    private val engine = MockEngine { request ->
        val path = request.url.encodedPath.substringAfterLast('/')
        requests += path
        val body = when (path) {
            "login" -> """{"accessToken":"a","refreshToken":"r","expiresAt":"2030-01-01T00:00:00Z"}"""
            "me" -> """{"id":"u1","email":"user@example.test","emailConfirmed":true,"roles":["editor"],"permissions":$permissions}"""
            else -> "{}"
        }
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        Dispatchers.setMain(Dispatchers.Unconfined)
        initKoin(config) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<SecureKeyStore> { InMemorySecureKeyStore() }
                    single<HttpClient> { createHttpClient(engine, HttpClientOptions(get(), config.apiBaseUrl, get(), maxRetries = 0)) }
                },
            )
        }
    }

    @AfterTest
    fun tearDown() {
        phone.viewModelStore.clear()
        stopKoin()
        Dispatchers.resetMain()
        Locale.setDefault(originalLocale)
    }

    private inline fun <reified T : Any> koin(): T = KoinPlatform.getKoin().get()

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun the_profile_is_requested_once_per_sign_in_and_again_only_on_demand() = runDesktopComposeUiTest(width = 420, height = 800) {
        setContent { phone.Content { App() } }
        waitForText("Email")
        onNodeWithText("Email").performTextInput("user@example.test")
        onNodeWithText("Password").performTextInput("secret")
        onNode(hasText("Sign in") and hasClickAction()).performClick()
        waitForText("Operations Workspace")

        repeat(2) {
            onNode(hasText("Profile") and hasClickAction()).performClick()
            waitForText("user@example.test")
            onNode(hasText("Home") and hasClickAction()).performClick()
            waitForText("Operations Workspace")
        }
        assertEquals(1, requests.count { it == "me" })

        onNode(hasText("Profile") and hasClickAction()).performClick()
        waitForText("user@example.test")
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File("build/ui-shots/profile-refresh.png").also { it.parentFile.mkdirs() })
        onNodeWithContentDescription("Refresh").performClick()
        waitUntil(timeoutMillis = 5_000) { requests.count { it == "me" } == 2 }
    }

    @Test
    fun a_button_appears_when_the_permission_is_granted_without_a_restart() = runDesktopComposeUiTest {
        koin<SessionManager>().start()
        setContent {
            Column {
                if (hasPermissions("notes.note.read")) Text("Notes")
                if (hasPermissions("notes.note.read", "notes.note.delete")) Text("Delete")
            }
        }
        onAllNodesWithText("Notes").assertCountEquals(0)

        runBlocking { koin<TokenProvider>().save("a", "r") }
        waitForText("Notes")
        onAllNodesWithText("Delete").assertCountEquals(0)

        permissions = """["notes.note.delete","notes.note.read"]"""
        runBlocking { koin<CurrentUser>().refresh() }
        waitForText("Delete")

        runBlocking { koin<TokenProvider>().clear() }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Notes").fetchSemanticsNodes().isEmpty() }
        onAllNodesWithText("Delete").assertCountEquals(0)
    }
}
