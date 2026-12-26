package org.structured_barebone.cmp_project

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.SessionMethod
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.client.requireSuccess
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.data.model.TokenPair
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.login.SignInContent
import org.structured_barebone.shared.model.Result
import java.util.Collections
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A package can sign in with a device key instead of an account without a change in the base: here a small one, written
 * only with the public types, against a fake of the backend's `Devices` module (`--auth devices`). The key takes the
 * place of the refresh token.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DeviceSignInTest {
    private val config = AppConfig("https://api.test")
    private val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val phone = RecreatableHost()
    private val originalLocale = Locale.getDefault()

    /** The fake server: one device, one valid access token at a time. */
    private var issued = 0
    private var expired = false
    private var deviceRevoked = false
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val engine = MockEngine { request ->
        val path = request.url.encodedPath.removePrefix("/api/v1")
        val token = request.headers[HttpHeaders.Authorization]
        calls += "${request.method.value} $path${if (token == null) "" else " with token"}"
        when {
            path == "/devices/register" -> respond("""{"deviceId":"d1","groupId":"g1","key":"k1"}""", HttpStatusCode.OK, json)
            path == "/devices/token" && deviceRevoked ->
                respond("""{"status":401,"code":"devices.invalid_key"}""", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.ContentType, "application/problem+json"))
            path == "/devices/token" -> {
                assertEquals("""{"deviceId":"d1","key":"k1"}""", request.body.toByteArray().decodeToString())
                expired = false
                respond("""{"accessToken":"access-${++issued}","expiresAt":"2030-01-01T00:00:00Z"}""", HttpStatusCode.OK, json)
            }
            expired || token != "Bearer access-$issued" -> respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            else -> respond("{}", HttpStatusCode.OK, json)
        }
    }

    // region The device package
    private fun String.field(name: String) = Regex(""""$name":"([^"]*)"""").find(this)!!.groupValues[1]

    private fun jsonBody(text: String) = TextContent(text, ContentType.Application.Json)

    private inner class DeviceKeyMethod(private val config: AppConfig) : SessionMethod {
        override suspend fun refresh(client: HttpClient, refreshToken: String): TokenPair {
            val (device, key) = refreshToken.split(' ')
            val answer = client.post(config.url("/devices/token")) { setBody(jsonBody("""{"deviceId":"$device","key":"$key"}""")) }
            return TokenPair(answer.requireSuccess().bodyAsText().field("accessToken"), refreshToken)
        }

        override suspend fun revoke(client: HttpClient, refreshToken: String) {
            client.delete(config.url("/devices/${refreshToken.substringBefore(' ')}"))
        }
    }

    private suspend fun pair(client: HttpClient, method: SessionMethod, tokens: TokenProvider) {
        val answer = client.post(config.url("/devices/register")) { setBody(jsonBody("""{"name":"Phone","pairingCode":"1234"}""")) }.bodyAsText()
        val first = method.refresh(client, "${answer.field("deviceId")} ${answer.field("key")}")
        tokens.save(first.accessToken, first.refreshToken)
    }

    private val devicePackage = FeatureModule(
        id = "device-sign-in",
        version = "1.0.0",
        koinModules = listOf(
            module {
                single<SessionMethod> { DeviceKeyMethod(get()) }
                single<UserRepository> {
                    object : UserRepository {
                        override suspend fun profile(): Result<UserProfile> = Result.Success(UserProfile(id = "g1", email = "", displayName = "Phone"))
                    }
                }
                single {
                    SignInContent {
                        val scope = rememberCoroutineScope()
                        Text("Pair this device", Modifier.clickable { scope.launch { pair(get(), get(), get()) } })
                    }
                }
            },
        ),
    )
    // endregion

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        Dispatchers.setMain(Dispatchers.Unconfined)
        startApp(config, AppFeatures(baseFeature, listOf(AppFeature(devicePackage)))) {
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

    private val tokens: TokenProvider get() = KoinPlatform.getKoin().get()

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.pairAndOpen() {
        setContent { phone.Content { App() } }
        waitForText("Pair this device")
        onAllNodesWithText("Email").assertCountEquals(0)
        onNodeWithText("Pair this device").performClick()
        waitForText("Operations Workspace")
    }

    private fun load() = runBlocking { runCatching { KoinPlatform.getKoin().get<HttpClient>().get(config.url("/notes")) } }

    @Test
    fun an_expired_access_token_is_renewed_with_the_device_key() = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()
        calls.clear()
        expired = true

        assertEquals(HttpStatusCode.OK, load().getOrThrow().status)

        assertEquals(listOf("GET /notes with token", "POST /devices/token", "GET /notes with token"), calls.toList())
        assertEquals("d1 k1", runBlocking { tokens.refreshToken() })
    }

    @Test
    fun a_revoked_device_returns_to_its_own_sign_in_screen() = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()
        expired = true
        deviceRevoked = true

        load()

        waitForText("Pair this device")
        waitForText("Your session has expired. Please sign in again.")
        assertNull(runBlocking { tokens.tokens() })
    }

    @Test
    fun signing_out_revokes_the_device_on_the_server() = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()
        calls.clear()

        runOnIdle { KoinPlatform.getKoin().get<SessionManager>().signOut() }

        waitForText("Pair this device")
        assertEquals(listOf("DELETE /devices/d1 with token"), calls.toList())
    }
}
