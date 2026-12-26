package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.height
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Page
import org.structured_barebone.shared.model.PagedListState
import org.structured_barebone.shared.model.PagedPhase
import org.structured_barebone.shared.model.Result
import org.structured_barebone.theme.AppTheme
import org.structured_barebone.theme.LocalReduceMotion
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.ListRowSkeleton
import org.structured_barebone.ui.PagedLazyGrid
import org.structured_barebone.ui.PagedLazyList
import org.structured_barebone.ui.SkeletonBlock
import org.structured_barebone.viewmodel.PagedList
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The list screen parts of `:ui` bound to a paged list, on a phone and in a wide window. */
@OptIn(ExperimentalTestApi::class)
class PagedListScreenTest {
    private val originalLocale = Locale.getDefault()
    private val offline = AppError(ErrorKind.NETWORK_UNREACHABLE)
    private val composed = mutableSetOf<Int>()
    private val scrollState = LazyGridState()
    private var state by mutableStateOf(PagedListState<String, Int>("a"))
    private var loadMoreCalls = 0
    private var retries = 0

    @BeforeTest
    fun setUp() = Locale.setDefault(Locale.ENGLISH)

    @AfterTest
    fun tearDown() = Locale.setDefault(originalLocale)

    @Composable
    private fun Row(number: Int) {
        composed += number
        ListRow("Row $number")
    }

    /** For review, next to the screenshots of `AppFlowTest`. */
    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    private fun DesktopComposeUiTest.showList() = setContent {
        AppTheme {
            PagedLazyList(state, { it }, "Nothing here", { loadMoreCalls++ }, { retries++ }, scrollState = scrollState) { Row(it) }
        }
    }

    private fun DesktopComposeUiTest.showGrid() = setContent {
        AppTheme {
            PagedLazyGrid(state, { it }, "Nothing here", { loadMoreCalls++ }, { retries++ }, scrollState = scrollState) { Row(it) }
        }
    }

    private fun DesktopComposeUiTest.scrollTo(index: Int) {
        runOnIdle { runBlocking { scrollState.scrollToItem(index) } }
        waitForIdle()
    }

    private fun loaded(count: Int, phase: PagedPhase = PagedPhase.Loaded, query: String = "a") =
        PagedListState(query, List(count) { it + 1 }, phase)

    @Test
    fun a_phone_list_of_1000_items_composes_only_the_visible_rows() = runDesktopComposeUiTest(width = 420, height = 800) {
        state = loaded(1_000)
        showList()

        onNodeWithText("Row 1").assertIsDisplayed()
        assertTrue(composed.size in 5..30, "composed ${composed.size} rows")

        scrollTo(999)
        onNodeWithText("Row 1000").assertIsDisplayed()
        assertTrue(composed.size in 10..60, "composed ${composed.size} rows")
    }

    @Test
    fun a_wide_grid_of_1000_items_has_columns_and_composes_only_the_visible_cells() =
        runDesktopComposeUiTest(width = 1100, height = 800) {
            state = loaded(1_000)
            showGrid()

            val first = onNodeWithText("Row 1").getUnclippedBoundsInRoot()
            assertEquals(first.top, onNodeWithText("Row 2").getUnclippedBoundsInRoot().top)
            assertTrue(composed.size in 10..100, "composed ${composed.size} cells")

            scrollTo(999)
            onNodeWithText("Row 1000").assertIsDisplayed()
            assertTrue(composed.size in 20..200, "composed ${composed.size} cells")
        }

    @Test
    fun the_next_page_is_requested_near_the_end_only() = runDesktopComposeUiTest(width = 420, height = 800) {
        state = loaded(100)
        showList()
        waitForIdle()
        assertEquals(0, loadMoreCalls)

        scrollTo(80)
        assertEquals(1, loadMoreCalls)
    }

    @Test
    fun a_failed_page_waits_for_the_user_to_retry() = runDesktopComposeUiTest(width = 420, height = 800) {
        state = loaded(3, PagedPhase.NextPageFailed(offline))
        showList()

        onNodeWithText("Cannot reach the server. Check your connection.").assertIsDisplayed()
        onNodeWithText("Row 3").assertIsDisplayed()
        assertEquals(0, loadMoreCalls)
        onNodeWithText("Try again").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun a_real_paged_list_loads_every_page_once_while_scrolling() = runDesktopComposeUiTest(width = 420, height = 800) {
        val cursors = mutableListOf<String?>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val list = PagedList<String, Int>("", scope, key = { it }) { _, cursor ->
            cursors += cursor
            val start = cursor?.toInt() ?: 0
            Result.Success(Page(List(50) { start + it + 1 }, (start + 50).toString().takeIf { start + 50 < 1_000 }))
        }
        list.start()
        setContent {
            AppTheme {
                val current by list.state.collectAsState()
                PagedLazyList(current, { it }, "Nothing here", list::loadMore, list::retry, scrollState = scrollState) { Row(it) }
            }
        }
        waitForIdle()
        assertEquals(1, cursors.size)

        while (list.state.value.phase != PagedPhase.End) scrollTo(list.state.value.items.size - 1)

        assertEquals(20, cursors.size)
        assertEquals((1..1_000).toList(), list.state.value.items)
        assertTrue(composed.size < 600, "composed ${composed.size} rows")
    }

    @Test
    fun every_phase_looks_different() = runDesktopComposeUiTest(width = 420, height = 800) {
        showList()
        fun shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        fun announces(text: String) = onAllNodesWithContentDescription(text).fetchSemanticsNodes().isNotEmpty()
        fun show(next: PagedListState<String, Int>) = runOnIdle { state = next }.also { waitForIdle() }

        // Not started: neither loading nor empty.
        waitForIdle()
        assertTrue(!shows("Nothing here") && !announces("Loading…"))

        show(PagedListState("a", phase = PagedPhase.FirstLoad))
        assertTrue(announces("Loading…") && !shows("Nothing here"))

        show(PagedListState("a", phase = PagedPhase.Empty))
        assertTrue(shows("Nothing here") && !announces("Loading…"))
        shot("list-empty")

        show(PagedListState("a", phase = PagedPhase.FirstPageFailed(offline)))
        assertTrue(shows("Try again") && !shows("Nothing here"))
        shot("list-first-page-failed")

        show(loaded(3, PagedPhase.Refreshing))
        assertTrue(shows("Row 3") && announces("Loading…"))

        show(loaded(3, PagedPhase.RefreshFailed(offline)))
        assertTrue(shows("Row 3") && shows("Try again"))
        shot("list-refresh-failed")

        show(loaded(3, PagedPhase.NextPageFailed(offline)))
        assertTrue(shows("Row 3") && shows("Try again"))
        shot("list-next-page-failed")

        show(loaded(3, PagedPhase.LoadingMore))
        assertTrue(shows("Row 3") && announces("Loading more…"))

        show(loaded(3, PagedPhase.End))
        assertTrue(shows("Row 3") && shows("End of the list"))
    }

    @Test
    fun a_limited_list_of_a_guest_offers_the_sign_in_wherever_it_ends() = runDesktopComposeUiTest(width = 420, height = 800) {
        val limit = AppError(ErrorKind.UNAUTHORIZED, code = "auth.guest_limit")
        var signIns = 0
        setContent {
            AppTheme {
                PagedLazyList(state, { it }, "Nothing here", { loadMoreCalls++ }, { retries++ }, onSignIn = { signIns++ }) { Row(it) }
            }
        }
        val ends = listOf(
            loaded(3, PagedPhase.End) to "Sign in to see more.",
            loaded(3, PagedPhase.NextPageFailed(limit)) to "Sign in to see more.",
            loaded(3, PagedPhase.RefreshFailed(limit)) to "Sign in to see this.",
            // The record may exist outside of what the guest may search.
            PagedListState<String, Int>("a", phase = PagedPhase.Empty) to "Sign in to see more.",
            PagedListState<String, Int>("a", phase = PagedPhase.FirstPageFailed(limit)) to "Sign in to see this.",
        )
        ends.forEachIndexed { index, (next, text) ->
            runOnIdle { state = next }
            onNodeWithText(text).assertIsDisplayed()
            assertTrue(onAllNodesWithText("Try again").fetchSemanticsNodes().isEmpty(), "$next")
            onNodeWithText("Sign in").performClick()
            assertEquals(index + 1, signIns, "$next")
        }

        // A failure that has nothing to do with the account is still one to repeat.
        runOnIdle { state = loaded(3, PagedPhase.NextPageFailed(offline)) }
        onNodeWithText("Try again").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun a_new_query_starts_at_the_top() = runDesktopComposeUiTest(width = 420, height = 800) {
        state = loaded(1_000)
        showList()
        scrollTo(500)

        runOnIdle { state = loaded(1_000, query = "b") }

        onNodeWithText("Row 1").assertIsDisplayed()
    }

    @Test
    fun items_that_replace_a_message_at_once_start_at_the_top() = runDesktopComposeUiTest(width = 420, height = 800) {
        showList()
        listOf(PagedPhase.Empty, PagedPhase.FirstPageFailed(offline)).forEach { message ->
            runOnIdle { state = PagedListState("a", phase = message) }
            waitForIdle()

            // A fast answer: the first load was never drawn in between.
            runOnIdle { state = loaded(60, PagedPhase.End) }

            onNodeWithText("Row 1").assertIsDisplayed()
        }
    }

    @Test
    fun a_skeleton_row_is_as_high_as_the_real_row() = runDesktopComposeUiTest(width = 420, height = 800) {
        setContent {
            AppTheme {
                Column {
                    ListRow("Title", Modifier.testTag("row"))
                    ListRowSkeleton(Modifier.testTag("row-skeleton"))
                    ListRow("Title", Modifier.testTag("tall"), subtitle = "Subtitle")
                    ListRowSkeleton(Modifier.testTag("tall-skeleton"), subtitle = true)
                }
            }
        }
        fun height(tag: String) = onNodeWithTag(tag).getUnclippedBoundsInRoot().height

        assertEquals(height("row"), height("row-skeleton"))
        assertEquals(height("tall"), height("tall-skeleton"))
    }

    @Test
    fun the_skeleton_moves_only_without_reduced_motion() {
        assertTrue(!skeletonFrames(reduceMotion = false).let { (first, later) -> first.contentEquals(later) })
        skeletonFrames(reduceMotion = true).let { (first, later) -> assertContentEquals(first, later) }
    }

    /** The pixels of a skeleton at two moments of its animation. */
    private fun skeletonFrames(reduceMotion: Boolean): Pair<IntArray, IntArray> {
        lateinit var frames: Pair<IntArray, IntArray>
        runDesktopComposeUiTest(width = 100, height = 100) {
            mainClock.autoAdvance = false
            setContent {
                // Inside the theme, which provides the setting of the computer that runs the test.
                AppTheme {
                    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) { SkeletonBlock(Modifier.testTag("s")) { Text("x") } }
                }
            }
            fun frame(): IntArray {
                mainClock.advanceTimeBy(400)
                val image = onRoot().captureToImage().toAwtImage()
                return image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
            }
            frames = frame() to frame()
        }
        return frames
    }
}
