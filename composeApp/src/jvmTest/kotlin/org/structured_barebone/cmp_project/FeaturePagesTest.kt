package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.Serializable
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.feature.FeatureVisibilityPolicy
import org.structured_barebone.feature.UserPermissions
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.AppNavigator
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.SlotContent
import org.structured_barebone.navigation.page
import org.structured_barebone.navigation.route.Screen
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.SafeArea
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Serializable
data object NotesPage

@Serializable
data class NotePage(val id: Int)

/**
 * A feature that uses everything a feature can contribute, installed next to the unchanged base and driven through
 * the real start-up and app shell; and the way between a list, its detail page and the menu.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class FeaturePagesTest {
    private val originalLocale = Locale.getDefault()
    private val phone = RecreatableHost()

    /** What the server allows; a change is announced like a real policy and real permissions do it. */
    private val visibleFeatures = MutableStateFlow(setOf("list"))
    private val heldPermissions = MutableStateFlow(setOf("notes.view"))
    private val opened = mutableListOf<Int>()

    private val notes = AppFeature(
        module = FeatureModule("notes", "1.0.0", listOf("list")),
        pages = listOf(
            page<NotesPage>(featureId = "list") { _, navigator -> NoteList(navigator) },
            page<NotePage>(parent = NotesPage::class, featureId = "list", permissions = setOf("notes.view")) { route, navigator ->
                opened += route.id
                Column {
                    ScreenHeader("Note", onBack = navigator::back)
                    Text("Text of note ${route.id}")
                }
            },
        ),
        // The label is borrowed: tests have no text resources.
        menu = listOf(MenuEntry(NotesPage, UiRes.string.action_refresh, UiRes.drawable.ic_refresh, order = 150, featureId = "list")),
        startPage = NotesPage,
        slots = listOf(
            SlotContent(AppSlot.TOP_BAR, featureId = "list") { navigator ->
                TextButton(onClick = { navigator.open(NotePage(7)) }) { Text("Newest note") }
            },
            SlotContent(AppSlot.HOME, order = 2) { SectionCard { ListRow("Second home section") } },
            SlotContent(AppSlot.HOME, order = 1) { SectionCard { ListRow("First home section") } },
            SlotContent(AppSlot.PROFILE) { navigator ->
                SectionCard { ListRow("Note settings", onClick = { navigator.openTopLevel(NotesPage) }) }
            },
        ),
    )

    @Composable
    private fun NoteList(navigator: AppNavigator) = Column {
        ScreenHeader("All notes")
        SafeArea {
            LazyColumn {
                items(100) { ListRow("Note $it", onClick = { navigator.open(NotePage(it)) }) }
            }
        }
    }

    private fun start(features: AppFeatures = AppFeatures(baseFeature, listOf(notes))) {
        startApp(AppConfig(), features) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<SecureKeyStore> { InMemorySecureKeyStore() }
                    single<FeatureVisibilityPolicy> {
                        object : FeatureVisibilityPolicy {
                            override val changes: Flow<Unit> = visibleFeatures.map { }
                            override fun isVisible(moduleId: String, featureId: String) = featureId in visibleFeatures.value
                        }
                    }
                    single<UserPermissions> {
                        object : UserPermissions {
                            override val changes: Flow<Unit> = heldPermissions.map { }
                            override fun holdsAll(permissions: Set<String>) = heldPermissions.value.containsAll(permissions)
                        }
                    }
                },
            )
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

    private fun DesktopComposeUiTest.show() = setContent { phone.Content { App() } }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.menuEntry(label: String) = onNode(isSelectable() and hasText(label))

    private fun DesktopComposeUiTest.menuLabels() = listOf("Home", "Refresh", "Profile")
        .filter { onAllNodes(isSelectable() and hasText(it)).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    /** An incomplete entry in `InstalledFeatures.kt` fails here, before an app is started with it. */
    @Test
    fun the_installed_features_are_complete_and_open_their_start_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(installedFeatures)
        show()
        waitForIdle()

        onAllNodes(isHeading()).onFirst().assertIsDisplayed()
    }

    @Test
    fun a_feature_adds_pages_a_start_page_and_slots_without_touching_the_base() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            start()
            show()

            waitForText("All notes")
            onNodeWithText("Newest note").assertIsDisplayed()
            menuEntry("Refresh").assertIsSelected()
            fun left(entry: String) = menuEntry(entry).fetchSemanticsNode().boundsInRoot.left
            assertTrue(left("Home") < left("Refresh") && left("Refresh") < left("Profile"), "The order of the entries")
            shot("feature-start-page")

            onNodeWithText("Note 3").performClick()
            waitForText("Text of note 3")
            menuEntry("Refresh").assertIsSelected()
            // The detail page has no entry of its own.
            onAllNodes(isSelectable()).assertCountEquals(3)
            shot("feature-detail")

            menuEntry("Home").performClick()
            waitForText("Operations Workspace")
            onNodeWithText("Second home section").performScrollTo()
            shot("feature-home-sections")
            val first = onNodeWithText("First home section").fetchSemanticsNode().positionInRoot.y
            assertTrue(first < onNodeWithText("Second home section").fetchSemanticsNode().positionInRoot.y)

            menuEntry("Profile").performClick()
            onNodeWithText("Note settings").performScrollTo()
            shot("feature-profile-section")
            onNodeWithText("Note settings").performClick()
            menuEntry("Refresh").assertIsSelected()
        }

    @Test
    fun what_the_user_may_not_see_is_neither_listed_nor_composed_and_follows_changes() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            heldPermissions.value = emptySet()
            start()
            show()
            waitForText("All notes")

            // The top bar button navigates to the route of a page that needs a permission.
            onNodeWithText("Newest note").performClick()
            waitForText("This page is not available for your account.")
            shot("page-unavailable")
            assertEquals(emptyList(), opened)

            runOnIdle { heldPermissions.value = setOf("notes.view") }
            waitForText("Text of note 7")
            assertEquals(listOf(7), opened.distinct())

            // Without the feature its start page goes too and the app starts on the first entry that is left.
            runOnIdle { visibleFeatures.value = emptySet() }
            waitForText("Operations Workspace")
            onAllNodesWithText("Newest note").assertCountEquals(0)
            assertEquals(listOf("Home", "Profile"), menuLabels())

            runOnIdle { visibleFeatures.value = setOf("list") }
            waitForText("All notes")
            assertEquals(listOf("Home", "Refresh", "Profile"), menuLabels())
        }

    @Test
    fun a_product_replaces_a_base_page_and_draws_no_menu() = runDesktopComposeUiTest(width = 420, height = 800) {
        val product = AppFeature(
            FeatureModule("product", "1.0.0"),
            pages = listOf(page<Screen.Template> { _, navigator -> TextButton({ navigator.open(Screen.Profile) }) { Text("Own home") } }),
        )
        start(AppFeatures(baseFeature.withoutPage(Screen.Template::class), listOf(product), showMenu = false))
        show()

        waitForText("Own home")
        onAllNodes(isSelectable()).assertCountEquals(0)
        onNodeWithText("Own home").performClick()
        waitForText("Appearance")
    }

    @Test
    fun a_second_click_neither_opens_a_page_twice_nor_goes_back_two_pages() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForText("All notes")
        menuEntry("Home").performClick()
        waitForText("Operations Workspace")

        mainClock.autoAdvance = false
        repeat(2) { onNodeWithText("Newest note").performClick() }
        mainClock.autoAdvance = true
        waitForText("Text of note 7")
        val back = onNodeWithContentDescription("Back")
        mainClock.autoAdvance = false
        repeat(2) { back.performClick() }
        mainClock.autoAdvance = true

        waitForText("Operations Workspace")
        onAllNodesWithText("All notes").assertCountEquals(0)
    }

    /** From the start to a record on the third page of the list. Returns where its row was. */
    private fun DesktopComposeUiTest.openRecord960(): Rect {
        waitForText("Operations Workspace")
        onNodeWithText("Sample records").performClick()
        waitForText("Sample record 1000")
        // Every search that fails ends at the last loaded row, which loads the next page.
        waitUntil(timeoutMillis = 10_000) {
            runCatching { onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Sample record 960")) }.isSuccess
        }
        val row = onNodeWithText("Sample record 960")
        val position = row.fetchSemanticsNode().boundsInRoot
        row.performClick()
        waitForText("Record details")
        return position
    }

    @Test
    fun back_from_a_record_returns_to_the_same_place_in_the_list() {
        listOf(420, 700, 1100).forEach { width ->
            runDesktopComposeUiTest(width = width, height = 800) {
                start(AppFeatures(baseFeature))
                show()
                val before = openRecord960()
                waitForText("Sample record 960")
                menuEntry("Home").assertIsSelected()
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

    /** Also what a rotated phone or an unfolded tablet does: the menu changes sides around the same page. */
    @Test
    fun a_resized_window_keeps_the_page_and_its_place_in_the_list() = runDesktopComposeUiTest(width = 1100, height = 800) {
        var width by mutableStateOf(420.dp)
        start(AppFeatures(baseFeature))
        setContent { Box(Modifier.width(width)) { phone.Content { App() } } }
        val before = openRecord960()

        width = 700.dp
        waitForText("Record details")
        width = 420.dp
        waitForText("Record details")
        onNodeWithContentDescription("Back").performClick()
        waitForText("Sample record 960")
        assertEquals(before, onNodeWithText("Sample record 960").fetchSemanticsNode().boundsInRoot)

        width = 700.dp
        waitForText("Sample record 960")
    }

    @Test
    fun a_restarted_process_restores_the_open_page_and_the_state_of_the_slots() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            // A new process creates new values, so nothing may depend on the identity of a feature or a slot.
            fun features() = AppFeatures(
                baseFeature,
                listOf(
                    notes.copy(
                        slots = listOf(
                            SlotContent(AppSlot.TOP_BAR) {
                                var count by rememberSaveable { mutableStateOf(0) }
                                TextButton(onClick = { count++ }) { Text("Count $count") }
                            },
                        ),
                    ),
                ),
            )
            start(features())
            show()
            waitForText("All notes")
            onNodeWithText("Note 3").performClick()
            waitForText("Text of note 3")
            onNodeWithText("Count 0").performClick()
            waitForText("Count 1")

            runOnIdle {
                stopKoin()
                start(features())
                phone.restartProcess()
            }

            waitForText("Text of note 3")
            onNodeWithText("Count 1").assertIsDisplayed()
            onNodeWithContentDescription("Back").performClick()
            waitForText("All notes")
        }

    @Test
    fun a_product_hides_the_entry_of_a_base_page_that_has_sub_pages() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppFeatures(baseFeature.withoutMenuEntry(Screen.Template::class)))
        show()
        openRecord960()

        assertEquals(listOf("Profile"), menuLabels())
        onNodeWithContentDescription("Back").performClick()
        waitForText("Sample record 960")
    }

    @Test
    fun a_menu_entry_keeps_its_pages_and_a_second_click_returns_to_the_first_one() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            start(AppFeatures(baseFeature))
            show()
            val before = openRecord960()

            menuEntry("Profile").performClick()
            waitForText("Appearance")
            menuEntry("Home").performClick()
            waitForText("Record details")

            menuEntry("Home").performClick()
            waitForIdle()
            onAllNodesWithText("Record details").assertCountEquals(0)
            assertEquals(before, onNodeWithText("Sample record 960").fetchSemanticsNode().boundsInRoot)
        }

    @Test
    fun an_entry_is_reachable_after_a_page_of_another_entry_was_opened_from_it() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            start(AppFeatures(baseFeature, listOf(notes.copy(startPage = null))))
            show()
            waitForText("Operations Workspace")
            menuEntry("Profile").performClick()
            waitForText("Appearance")
            onNodeWithText("Newest note").performClick()
            waitForText("Text of note 7")
            menuEntry("Refresh").assertIsSelected()

            menuEntry("Refresh").performClick()
            waitForText("All notes")
            menuEntry("Profile").performClick()
            waitForText("Appearance")

            onNodeWithText("Newest note").performClick()
            waitForText("Text of note 7")
            menuEntry("Home").performClick()
            waitForText("Operations Workspace")
            menuEntry("Profile").performClick()
            waitForText("Appearance")
            menuEntry("Profile").assertIsSelected()
        }
}
