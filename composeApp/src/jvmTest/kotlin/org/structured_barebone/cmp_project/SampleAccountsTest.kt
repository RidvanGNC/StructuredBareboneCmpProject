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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.navigation.AppFeatures
import java.io.File
import java.util.Collections
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Accounts without a backend, with the real Koin modules. Nothing may go to the network or into the secure store. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SampleAccountsTest {
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val engine = MockEngine { request ->
        requests += request.url.toString()
        respond("")
    }
    private val untouchableStore = object : SecureKeyStore {
        override suspend fun load(key: String) = error("read $key")
        override suspend fun save(key: String, bytes: ByteArray) = error("wrote $key")
        override suspend fun clear(key: String) = error("cleared $key")
    }
    private val phone = RecreatableHost()
    private val originalLocale = Locale.getDefault()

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

    private fun DesktopComposeUiTest.open(config: AppConfig) {
        startApp(config, AppFeatures(baseFeature)) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<SecureKeyStore> { untouchableStore }
                    single<HttpClient> { createHttpClient(engine) }
                },
            )
        }
        setContent { phone.Content { App() } }
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    @Test
    fun signing_in_the_profile_and_signing_out_work_without_a_network() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig(accountMode = AccountMode.REQUIRED, debugBuild = true))
        waitForText("Sample accounts")
        onAllNodesWithText("Password: sample-password").assertCountEquals(2)
        shot("login-sample-accounts")

        onNodeWithText("member@example.test").performClick()
        onNode(hasText("Sign in") and hasClickAction()).performClick()
        waitForText("Operations Workspace")
        onNodeWithText("Profile").performClick()
        waitForText("Sample Member")

        onNode(hasText("Sign out") and hasClickAction()).performClick()
        waitForText("Sign out?")
        onAllNodesWithText("Sign out").run { this[fetchSemanticsNodes().size - 1] }.performClick()
        waitForText("Sample accounts")

        assertEquals(emptyList(), requests.toList())
    }

    @Test
    fun a_release_build_opens_without_accounts_and_shows_no_sample_password() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig(accountMode = AccountMode.REQUIRED, debugBuild = false))

        waitForText("Operations Workspace")
        onAllNodesWithText("Sample accounts").assertCountEquals(0)
    }

    @Test
    fun a_backend_never_comes_with_sample_accounts() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig("https://api.test", debugBuild = true))

        waitForText("Email")
        onAllNodesWithText("Sample accounts").assertCountEquals(0)
    }

    @Test
    fun an_app_with_optional_accounts_opens_for_everybody() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig(accountMode = AccountMode.OPTIONAL, debugBuild = true))

        waitForText("Operations Workspace")
    }

    /** The rule itself is tested in `AccountModeTest`; it is only as good as what each host says about its build. */
    @Test
    fun every_host_reads_from_its_build_whether_it_is_a_debug_build() {
        val hosts = mapOf(
            // setup:if android
            "../androidApp/src/main/kotlin/org/structured_barebone/cmp_project/MainActivity.kt" to
                listOf("val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0", "debugBuild = debuggable,"),
            // setup:end
            // setup:if desktop
            "../desktopApp/src/jvmMain/kotlin/org/structured_barebone/desktop/Main.kt" to listOf("config = app.config()"),
            // setup:end
            "src/iosMain/kotlin/org/structured_barebone/cmp_project/MainViewController.kt" to listOf("debugBuild = Platform.isDebugBinary,"),
        )
        for ((file, expected) in hosts) {
            val code = File(file).readText()
            for (line in expected) assertTrue(line in code, "$file no longer contains '$line'")
        }
    }
}
