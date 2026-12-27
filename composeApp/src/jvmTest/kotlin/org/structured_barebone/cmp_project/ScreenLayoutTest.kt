package org.structured_barebone.cmp_project

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.PlatformWindowInsetsProviderNode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.AppTheme
import org.structured_barebone.theme.LocalLayoutSize
import org.structured_barebone.theme.showsTwoPanes
import org.structured_barebone.ui.AppTextField
import org.structured_barebone.ui.AvatarCircle
import org.structured_barebone.ui.ListDetailLayout
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.LocalHeaderActions
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.TypeToConfirmDialog
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Layout of the shared screen parts: keyboard and system areas, and the three window widths. */
@OptIn(ExperimentalTestApi::class)
class ScreenLayoutTest {
    @Test
    fun the_lowest_field_stays_visible_above_the_keyboard() = runDesktopComposeUiTest(width = 400, height = 800) {
        var keyboard by mutableIntStateOf(0)
        setContent {
            AppTheme {
                Column(modifier = Modifier.fillMaxSize().keyboard(keyboard)) {
                    Column(modifier = Modifier.weight(1f)) {
                        ScreenHeader("Form")
                        ScreenBody {
                            repeat(12) { AppTextField(value = "", onValueChange = {}, label = "Field $it") }
                            AppTextField(value = "", onValueChange = {}, label = "Last field")
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(80.dp))
                }
            }
        }
        onNodeWithText("Last field").performScrollTo().performClick()

        keyboard = KEYBOARD
        waitForIdle()

        val field = onNodeWithText("Last field").fetchSemanticsNode().boundsInRoot
        assertTrue(field.height > 0 && field.bottom <= 800 - KEYBOARD, "The field ends at ${field.bottom}, the keyboard starts at ${800 - KEYBOARD}")
    }

    @Test
    fun a_bar_below_the_body_is_not_added_to_the_keyboard() = runDesktopComposeUiTest(width = 400, height = 800) {
        setContent {
            AppTheme {
                Column(modifier = Modifier.fillMaxSize().keyboard(KEYBOARD)) {
                    Box(modifier = Modifier.weight(1f)) {
                        ScreenBody { Box(modifier = Modifier.fillMaxWidth().height(2000.dp).testTag("content")) }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(80.dp))
                }
            }
        }
        waitForIdle()

        // The content is cut off exactly where the keyboard starts, with no empty strip above it.
        assertEquals(800f - KEYBOARD, onNodeWithTag("content").fetchSemanticsNode().boundsInRoot.bottom)
    }

    @Test
    fun content_uses_the_width_its_kind_allows() {
        // Window width to the expected width of normal and of wide content, both without the outer padding.
        listOf(Triple(400, 400, 400), Triple(700, 700, 700), Triple(1400, 720, 1280)).forEach { (window, normal, wide) ->
            runDesktopComposeUiTest(width = window, height = 800) {
                var maxWidth by mutableStateOf(AppLayout.contentMaxWidth)
                setContent {
                    AppTheme { ScreenBody(maxWidth = maxWidth) { Box(modifier = Modifier.fillMaxWidth().height(10.dp).testTag("content")) } }
                }
                fun width() = onNodeWithTag("content").fetchSemanticsNode().boundsInRoot.width.toInt()
                assertEquals(normal - 2 * PADDING, width(), "normal content in a window of $window")

                maxWidth = AppLayout.wideContentMaxWidth
                waitForIdle()
                assertEquals(wide - 2 * PADDING, width(), "wide content in a window of $window")
            }
        }
    }

    @Test
    fun list_and_detail_share_a_wide_window_and_take_turns_in_a_narrow_one() {
        listOf(400 to false, 700 to false, 1000 to true).forEach { (window, twoPanes) ->
            runDesktopComposeUiTest(width = window, height = 400) {
                var open by mutableStateOf(false)
                setContent {
                    AppTheme {
                        ListDetailLayout(
                            showDetail = open,
                            list = { ScreenBody { repeat(40) { ListRow("Entry $it", onClick = { open = true }) } } },
                            detail = {
                                Column {
                                    ScreenHeader("Detail", onBack = { open = false }.takeUnless { LocalLayoutSize.current.showsTwoPanes })
                                }
                            },
                        )
                    }
                }
                onNodeWithText("Entry 30").performScrollTo()
                val before = onNodeWithText("Entry 30").fetchSemanticsNode().boundsInRoot
                onNodeWithText("Entry 30").performClick()

                onNodeWithText("Detail").assertIsDisplayed()
                if (twoPanes) {
                    onNodeWithText("Entry 30").assertIsDisplayed()
                    onNodeWithContentDescription("Back").assertDoesNotExist()
                } else {
                    onNodeWithText("Entry 30").assertDoesNotExist()
                    // The name of the button is a resource, which is loaded after the first frame.
                    waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty() }
                    onNodeWithContentDescription("Back").performClick()
                    onNodeWithText("Detail").assertDoesNotExist()
                }
                assertEquals(before, onNodeWithText("Entry 30").fetchSemanticsNode().boundsInRoot, "The list keeps its position")
            }
        }
    }

    @Test
    fun two_panes_show_the_actions_of_the_app_once() = runDesktopComposeUiTest(width = 1000, height = 400) {
        setContent {
            AppTheme {
                CompositionLocalProvider(LocalHeaderActions provides { Text("App action") }) {
                    ListDetailLayout(showDetail = true, list = { ScreenHeader("List") }, detail = { ScreenHeader("Detail") })
                }
            }
        }

        onNodeWithText("Detail").assertIsDisplayed()
        onNodeWithText("App action").assertIsDisplayed()
    }

    @Test
    fun the_detail_keeps_what_was_entered_when_the_window_is_resized() = runDesktopComposeUiTest(width = 1000, height = 400) {
        var width by mutableStateOf(700.dp)
        setContent {
            Box(modifier = Modifier.width(width)) {
                AppTheme {
                    ListDetailLayout(showDetail = true, list = {}, detail = {
                        var note by rememberSaveable { mutableStateOf("empty") }
                        Text(note, modifier = Modifier.clickable { note = "typed" })
                    })
                }
            }
        }
        onNodeWithText("empty").performClick()

        listOf(1000.dp, 700.dp).forEach {
            width = it
            onNodeWithText("typed").assertIsDisplayed()
        }
    }

    /** A phone held sideways with the largest font. */
    @Test
    fun the_field_of_a_dialog_can_be_reached_when_the_dialog_does_not_fit() = runDesktopComposeUiTest(width = 640, height = 360) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                AppTheme {
                    TypeToConfirmDialog(
                        title = "Delete the project?",
                        message = "All of its records are deleted for everybody. This cannot be undone.",
                        phrase = "project",
                        fieldLabel = "Name of the project",
                        confirmLabel = "Delete",
                        onConfirm = {},
                        onDismiss = {},
                    )
                }
            }
        }
        onNodeWithText("Delete").assertIsNotEnabled()

        onNode(hasSetTextAction()).performScrollTo().performTextInput("project")

        onNodeWithText("Delete").assertIsEnabled()
    }

    @Test
    fun the_initial_of_a_name_is_the_capital_letter_of_the_language() {
        val original = Locale.getDefault()
        try {
            listOf("tr-TR" to "İ", "en-US" to "I").forEach { (language, initial) ->
                Locale.setDefault(Locale.forLanguageTag(language))
                runDesktopComposeUiTest {
                    setContent { AppTheme { AvatarCircle("i") } }
                    onNodeWithText(initial).assertIsDisplayed()
                }
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    private companion object {
        const val KEYBOARD = 300
        const val PADDING = 16
    }
}

/** Reports a software keyboard of [height] pixels to everything inside, as a phone does; the desktop has none. */
private fun Modifier.keyboard(height: Int): Modifier = this then KeyboardElement(height)

private data class KeyboardElement(val height: Int) : ModifierNodeElement<KeyboardNode>() {
    override fun create() = KeyboardNode(height)
    override fun update(node: KeyboardNode) = node.update(height)
}

@OptIn(InternalComposeUiApi::class)
private class KeyboardNode(private var height: Int) : PlatformWindowInsetsProviderNode() {
    fun update(height: Int) {
        this.height = height
        windowInsetsInvalidated()
    }

    override fun calculatePlatformInsets(ancestorWindowInsets: PlatformWindowInsets) = object : PlatformWindowInsets {
        override val ime = PlatformInsets(bottom = height)
    }
}
