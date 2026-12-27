package org.structured_barebone.packages.sample

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.cmp_project.App
import org.structured_barebone.cmp_project.TestMain
import org.structured_barebone.cmp_project.baseFeature
import org.structured_barebone.cmp_project.openLink
import org.structured_barebone.cmp_project.startApp
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The samples in the real app shell. Screenshots are written to `build/ui-shots`. */
@OptIn(ExperimentalTestApi::class)
class SampleAppTest {
    private val originalLocale = Locale.getDefault()
    private val main = TestMain()
    private val viewModels = ViewModelStore()

    /** The samples never talk to a server. */
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val engine = MockEngine { request ->
        requests += request.url.toString()
        respond("")
    }

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        main.install()
    }

    @AfterTest
    fun tearDown() {
        main.uninstall(listOf(viewModels))
        Locale.setDefault(originalLocale)
        assertEquals(emptyList(), requests.toList())
    }

    private fun DesktopComposeUiTest.open(config: AppConfig = AppConfig(), fontScale: Float = 1f) {
        startApp(config, AppFeatures(baseFeature, listOf(sampleFeature))) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<SecureKeyStore> { InMemorySecureKeyStore() }
                    single<HttpClient> { createHttpClient(engine) }
                },
            )
        }
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore = viewModels
        }
        setContent {
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides owner,
                LocalDensity provides Density(density = 1f, fontScale = fontScale),
            ) { App() }
        }
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil("'$text' is shown", timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.menuEntry(label: String) = onNode(isSelectable() and hasText(label))

    /** Every search that fails ends at the last loaded row, which loads the next page. */
    private fun DesktopComposeUiTest.scrollToRow(text: String) = waitUntil("'$text' is in the list", timeoutMillis = 10_000) {
        runCatching { onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text)) }.isSuccess
    }

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    @Test
    fun the_app_opens_with_the_samples_and_the_home_page_leads_to_them() {
        listOf(420 to "compact", 700 to "medium", 1300 to "expanded").forEach { (width, name) ->
            runDesktopComposeUiTest(width = width, height = 800) {
                open()
                waitForText("Operations Workspace")
                menuEntry("Samples").assertIsSelected()
                shot("workspace-$name")

                menuEntry("Home").performClick()
                waitForText("A SaaS workspace fixture for the mobile and desktop template.")
                onAllNodesWithText("There is nothing here yet.").assertCountEquals(0)
                shot("home-$name")
                onNodeWithText("Operations Workspace").performClick()
                waitForText("Northstar Studio")
                menuEntry("Samples").assertIsSelected()
            }
            tearDown()
            setUp()
        }
    }

    @Test
    fun the_language_can_be_changed_on_the_sample_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        waitForText("Operations Workspace")
        onNodeWithText("Türkçe").performScrollTo().performClick()

        waitForText("Operasyon Çalışma Alanı")
        menuEntry("Örnekler").assertIsSelected()
        waitForText("Örnek veri")
        onAllNodesWithText("Template Data").assertCountEquals(0)
        shot("workspace-turkish")
    }

    @Test
    fun the_chips_of_the_sample_page_are_readable_with_the_largest_font() = runDesktopComposeUiTest(width = 360, height = 800) {
        open(fontScale = 2f)
        waitForText("Operations Workspace")
        select(AppLanguage.TURKISH)
        waitForText("Operasyon Çalışma Alanı")
        chipsAreReadable("turkish", "2 paket etkin", "Türkçe")
        select(AppLanguage.ENGLISH)
        waitForText("Operations Workspace")
        chipsAreReadable("english", "2 packages enabled", "Türkçe")
    }

    private fun DesktopComposeUiTest.chipsAreReadable(language: String, vararg labels: String) {
        onNodeWithText(labels.last()).performScrollTo()
        shot("workspace-large-font-$language")
        labels.forEach { label ->
            val chip = onNodeWithText(label).performScrollTo().assertIsDisplayed().fetchSemanticsNode().size
            assertTrue(chip.width > chip.height, "The chip '$label' is $chip")
        }
    }

    @Test
    fun the_sample_list_can_be_refreshed_with_the_largest_font() = runDesktopComposeUiTest(width = 360, height = 800) {
        open(fontScale = 2f)
        waitForText("Operations Workspace")
        onNodeWithText("Sample records").performClick()
        select(AppLanguage.TURKISH)
        refreshIsUsable("turkish", "Yenile")
        select(AppLanguage.ENGLISH)
        refreshIsUsable("english", "Refresh")
    }

    private fun DesktopComposeUiTest.refreshIsUsable(language: String, label: String) {
        waitUntil("'$label' is there", timeoutMillis = 5_000) {
            onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
        }
        shot("records-large-font-$language")
        onNodeWithContentDescription(label).assertIsDisplayed().assertWidthIsAtLeast(40.dp)
    }

    private fun DesktopComposeUiTest.select(language: AppLanguage) =
        runOnIdle { KoinPlatform.getKoin().get<LanguageRepository>().select(language) }

    @Test
    fun the_sample_list_loads_searches_and_filters_on_a_phone() = runDesktopComposeUiTest(width = 420, height = 800) {
        sampleList("records-compact")
    }

    @Test
    fun the_sample_list_loads_searches_and_filters_in_a_wide_window() = runDesktopComposeUiTest(width = 1100, height = 800) {
        sampleList("records-wide")
    }

    private fun DesktopComposeUiTest.sampleList(shotName: String) {
        open()
        waitForText("Operations Workspace")

        onNodeWithText("Sample records").performClick()
        waitForIdle()
        shot("$shotName-loading")
        waitForText("Sample record 1000")
        shot(shotName)

        onNodeWithText("Search records").performTextInput("record 99")
        onAllNodesWithText("Sample record 1000").assertCountEquals(0)
        waitForText("Sample record 999")

        onNodeWithText("Open only").performClick()
        waitForText("Sample record 998")
        onAllNodesWithText("Sample record 999").assertCountEquals(0)
        shot("$shotName-filtered")

        onNodeWithContentDescription("Clear").performClick()
        waitForText("Sample record 1000")
    }

    @Test
    fun back_from_a_record_returns_to_the_same_place_in_the_list() {
        listOf(420, 700, 1100).forEach { width ->
            runDesktopComposeUiTest(width = width, height = 800) {
                open()
                val before = openRecord960()
                waitForText("Sample record 960")
                menuEntry("Samples").assertIsSelected()
                shot("record-detail-$width")

                onNodeWithContentDescription("Back").performClick()
                waitForIdle()

                onAllNodesWithText("Record details").assertCountEquals(0)
                assertEquals(before, onNodeWithText("Sample record 960").fetchSemanticsNode().boundsInRoot, "width $width")
            }
            tearDown()
            setUp()
        }
    }

    /** From the start to a record on the third page of the list. Returns where its row was. */
    private fun DesktopComposeUiTest.openRecord960(): Rect {
        waitForText("Operations Workspace")
        onNodeWithText("Sample records").performClick()
        waitForText("Sample record 1000")
        scrollToRow("Sample record 960")
        val row = onNodeWithText("Sample record 960")
        val position = row.fetchSemanticsNode().boundsInRoot
        row.performClick()
        waitForText("Record details")
        return position
    }

    @Test
    fun a_link_opens_a_record_and_back_leads_to_the_start_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig(linkHost = "app.test"))
        waitForText("Operations Workspace")

        openLink("https://app.test/samples/960")
        waitForText("Record details")
        onNodeWithText("Sample record 960").assertIsDisplayed()

        onNodeWithContentDescription("Back").performClick()
        waitForText("Operations Workspace")
        onAllNodesWithText("Record details").assertCountEquals(0)
    }

    @Test
    fun without_a_backend_a_guest_sees_forty_records_and_all_after_signing_in() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AppConfig(accountMode = AccountMode.OPTIONAL, debugBuild = true))
        waitForText("Operations Workspace")
        onNodeWithText("Sample records").performClick()
        waitForText("Sample record 1000")
        scrollToRow("Sign in to see more.")
        onNodeWithText("Sample record 961").assertIsDisplayed()

        onNode(hasText("Sign in") and hasClickAction()).performClick()
        waitForText("Sample accounts")
        onNodeWithText("member@example.test").performClick()
        onNode(hasText("Sign in") and hasClickAction()).performClick()

        scrollToRow("Sample record 950")
    }
}
