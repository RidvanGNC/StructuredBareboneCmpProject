package org.structured_barebone.cmp_project

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.navigation.AppFeatures
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The way from a server that refuses this version (426) to the page with the new one. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class UpdateRequiredTest {
    private val originalLocale = Locale.getDefault()
    private val phone = RecreatableHost()
    private val address = "https://example.test/download"
    private val opened = mutableListOf<String>()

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

    /** Shows the app, whose server answers every request with 426, and signs in. */
    private fun DesktopComposeUiTest.useOldVersion(updateUrl: String?, open: (String) -> Unit = { opened += it }) {
        val config = AppConfig("https://api.test", updateUrl = updateUrl)
        startApp(config, AppFeatures(baseFeature)) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<TokenProvider> { InMemoryTokenProvider() }
                    single<HttpClient> {
                        createHttpClient(
                            MockEngine { respond("", HttpStatusCode.UpgradeRequired) },
                            HttpClientOptions(apiBaseUrl = config.apiBaseUrl, updateGate = get()),
                        )
                    }
                },
            )
        }
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) = open(uri)
        }
        setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) { phone.Content { App() } }
        }
        onNodeWithText("Email").performTextInput("user@example.test")
        onNodeWithText("Password").performTextInput("secret")
        onNode(hasText("Sign in") and hasClickAction()).performClick()
        waitForText("Update required")
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    @Test
    fun an_old_version_leads_to_the_download_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        useOldVersion(address)
        shot("update-required")

        onNodeWithText("Get the update").performClick()

        assertEquals(listOf(address), opened)
        onAllNodesWithText("Email").assertCountEquals(0)
    }

    @Test
    fun without_an_address_there_is_no_button() = runDesktopComposeUiTest(width = 420, height = 800) {
        useOldVersion(updateUrl = null)

        onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun a_device_that_cannot_open_the_page_shows_its_address() = runDesktopComposeUiTest(width = 420, height = 800) {
        useOldVersion(address) { throw IllegalArgumentException("no browser") }

        onNodeWithText("Get the update").performClick()

        waitForText("The page could not be opened. Open this address in a browser: $address")
        shot("update-open-failed")
    }
}
