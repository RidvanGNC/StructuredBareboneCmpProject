package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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
import org.structured_barebone.shared.model.Page
import org.structured_barebone.shared.model.Result
import org.structured_barebone.theme.LayoutSize
import org.structured_barebone.theme.LocalLayoutSize
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.PagedLazyGrid
import org.structured_barebone.ui.PagedLazyList
import org.structured_barebone.ui.SafeArea
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.SectionCard
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import org.structured_barebone.viewmodel.PagedList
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
@OptIn(ExperimentalTestApi::class)
class FeaturePagesTest {
    private val originalLocale = Locale.getDefault()
    private val main = TestMain()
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

    private class NotesViewModel : ViewModel() {
        val notes = PagedList(Unit, viewModelScope, key = { id: Int -> id }) { _, cursor ->
            delay(50)
            val start = cursor?.toInt() ?: 0
            Result.Success(Page((start until start + 20).toList(), nextCursor = "${start + 20}".takeIf { start < 80 }))
        }
    }

    /** 100 notes in pages of 20: a list on phones and a grid on wider windows, as a real feature has it. */
    @Composable
    private fun NoteList(navigator: AppNavigator) = Column {
        val notes = viewModel { NotesViewModel() }.notes
        val state by notes.state.collectAsStateWithLifecycle()
        LaunchedEffect(notes) { notes.start() }
        val scrollState = rememberLazyGridState()
        val row = @Composable { id: Int -> ListRow("Note $id", onClick = { navigator.open(NotePage(id)) }) }
        ScreenHeader("All notes")
        SafeArea {
            if (LocalLayoutSize.current == LayoutSize.Compact) {
                PagedLazyList(state, { it }, "No notes", notes::loadMore, notes::retry, scrollState = scrollState, row = row)
            } else {
                PagedLazyGrid(state, { it }, "No notes", notes::loadMore, notes::retry, scrollState = scrollState, cell = row)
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
        main.install()
    }

    @AfterTest
    fun tearDown() {
        main.uninstall(phone.viewModelStores)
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

            waitForText("Note 3")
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
            waitForHome()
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
            waitForHome()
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
            pages = listOf(page<Screen.Home> { _, navigator -> TextButton({ navigator.open(Screen.Profile) }) { Text("Own home") } }),
        )
        start(AppFeatures(baseFeature.withoutPage(Screen.Home::class), listOf(product), showMenu = false))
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
        waitForHome()

        mainClock.autoAdvance = false
        repeat(2) { onNodeWithText("Newest note").performClick() }
        mainClock.autoAdvance = true
        waitForText("Text of note 7")
        val back = onNodeWithContentDescription("Back")
        mainClock.autoAdvance = false
        repeat(2) { back.performClick() }
        mainClock.autoAdvance = true

        waitForHome()
        onAllNodesWithText("All notes").assertCountEquals(0)
    }

    /** From the start to a note on the third page of the list. Returns where its row was. */
    private fun DesktopComposeUiTest.openNote45(): Rect {
        waitForText("Note 0")
        // Every search that fails ends at the last loaded row, which loads the next page.
        waitUntil(timeoutMillis = 10_000) {
            runCatching { onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Note 45")) }.isSuccess
        }
        val row = onNodeWithText("Note 45")
        val position = row.fetchSemanticsNode().boundsInRoot
        row.performClick()
        waitForText("Text of note 45")
        return position
    }

    @Test
    fun back_from_a_sub_page_returns_to_the_same_place_in_the_list() {
        listOf(420, 700, 1100).forEach { width ->
            runDesktopComposeUiTest(width = width, height = 800) {
                start()
                show()
                val before = openNote45()
                menuEntry("Refresh").assertIsSelected()
                shot("feature-detail-$width")

                onNodeWithContentDescription("Back").performClick()
                waitForIdle()

                onAllNodesWithText("Text of note 45").assertCountEquals(0)
                assertEquals(before, onNodeWithText("Note 45").fetchSemanticsNode().boundsInRoot, "width $width")
            }
            tearDown()
            setUp()
        }
    }

    /** Also what a rotated phone or an unfolded tablet does: the menu changes sides around the same page. */
    @Test
    fun a_resized_window_keeps_the_page_and_its_place_in_the_list() = runDesktopComposeUiTest(width = 1100, height = 800) {
        var width by mutableStateOf(420.dp)
        start()
        setContent { Box(Modifier.width(width)) { phone.Content { App() } } }
        val before = openNote45()

        width = 700.dp
        waitForText("Text of note 45")
        width = 420.dp
        waitForText("Text of note 45")
        onNodeWithContentDescription("Back").performClick()
        waitForText("Note 45")
        assertEquals(before, onNodeWithText("Note 45").fetchSemanticsNode().boundsInRoot)

        width = 700.dp
        waitForText("Note 45")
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
            waitForText("Note 3")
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
        val rows = AppFeature(
            FeatureModule("rows", "1.0.0"),
            pages = listOf(
                page<NotePage>(parent = Screen.Home::class) { route, navigator -> ScreenHeader("Row page ${route.id}", onBack = navigator::back) },
            ),
            slots = listOf(
                SlotContent(AppSlot.HOME) { navigator ->
                    SectionCard { repeat(40) { ListRow("Row $it", onClick = { navigator.open(NotePage(it)) }) } }
                },
            ),
        )
        start(AppFeatures(baseFeature.withoutMenuEntry(Screen.Home::class), listOf(rows)))
        show()
        waitForHome()
        val before = onNodeWithText("Row 35").performScrollTo().fetchSemanticsNode().boundsInRoot
        onNodeWithText("Row 35").performClick()
        waitForText("Row page 35")

        assertEquals(listOf("Profile"), menuLabels())
        onNodeWithContentDescription("Back").performClick()
        waitForHome()
        waitForIdle()
        assertEquals(before, onNodeWithText("Row 35").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun a_menu_entry_keeps_its_pages_and_a_second_click_returns_to_the_first_one() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            start()
            show()
            val before = openNote45()

            menuEntry("Profile").performClick()
            waitForText("Appearance")
            menuEntry("Refresh").performClick()
            waitForText("Text of note 45")

            menuEntry("Refresh").performClick()
            waitForIdle()
            onAllNodesWithText("Text of note 45").assertCountEquals(0)
            assertEquals(before, onNodeWithText("Note 45").fetchSemanticsNode().boundsInRoot)
        }

    @Test
    fun an_entry_is_reachable_after_a_page_of_another_entry_was_opened_from_it() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            start(AppFeatures(baseFeature, listOf(notes.copy(startPage = null))))
            show()
            waitForHome()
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
            waitForHome()
            menuEntry("Profile").performClick()
            waitForText("Appearance")
            menuEntry("Profile").assertIsSelected()
        }

    /** A page without a menu entry of its own can be named too. */
    @Test
    fun the_navigator_can_go_to_a_sub_page_like_to_a_menu_entry() = runDesktopComposeUiTest(width = 420, height = 800) {
        val shortcut = SlotContent(AppSlot.PROFILE) { navigator ->
            SectionCard { ListRow("Note 5 at once", onClick = { navigator.openTopLevel(NotePage(5)) }) }
        }
        start(AppFeatures(baseFeature, listOf(notes.copy(slots = listOf(shortcut)))))
        show()
        waitForText("All notes")
        menuEntry("Profile").performClick()
        waitForText("Appearance")

        onNodeWithText("Note 5 at once").performScrollTo().performClick()

        waitForText("Text of note 5")
        menuEntry("Refresh").assertIsSelected()
    }
}
