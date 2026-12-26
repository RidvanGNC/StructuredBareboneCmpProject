package org.structured_barebone.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.awt.ComposeWindow
import org.junit.Assume.assumeFalse
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.feature.FeatureRegistry
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.SetupNavGraph
import org.structured_barebone.navigation.page
import org.structured_barebone.navigation.route.Screen
import org.structured_barebone.theme.AppTheme
import java.awt.Component
import java.awt.Container
import java.awt.GraphicsEnvironment
import java.awt.event.KeyEvent
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Escape goes back. The desktop window of Compose turns the key into a back event, which the test window of the
 * Compose UI tests does not do, so this needs a real window and does not run on a computer without a display.
 */
class EscapeKeyTest {
    @Volatile
    private var shown = ""

    private val features = AppFeatures(
        AppFeature(
            FeatureModule("base", "1.0.0"),
            pages = listOf(
                page<Screen.Template> { _, navigator ->
                    LaunchedEffect(Unit) {
                        // Opens the sub page once; after the return the list stays.
                        if (shown.isEmpty()) navigator.open(Screen.SampleRecord(1)) else shown = "list"
                    }
                },
                page<Screen.SampleRecord> { _, _ -> LaunchedEffect(Unit) { shown = "record" } },
            ),
            startPage = Screen.Template,
        ),
    )

    private fun waitFor(expected: String) {
        val end = System.nanoTime() + 10_000_000_000
        while (shown != expected && System.nanoTime() < end) Thread.sleep(20)
        assertEquals(expected, shown)
    }

    private fun components(container: Container): List<Component> =
        container.components.flatMap { listOf(it) + if (it is Container) components(it) else emptyList() }

    private fun ComposeWindow.pressEscape() = SwingUtilities.invokeAndWait {
        val target = components(this).first { it.keyListeners.isNotEmpty() }
        val event = KeyEvent(target, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED)
        target.keyListeners.forEach { it.keyPressed(event) }
    }

    @Test
    fun escape_returns_from_a_sub_page() {
        assumeFalse(GraphicsEnvironment.isHeadless())
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = ComposeWindow().apply {
                isAutoRequestFocus = false
                setBounds(OFF_SCREEN, OFF_SCREEN, 400, 400)
                setContent { AppTheme { SetupNavGraph(features, FeatureAccess(FeatureRegistry(features.modules))) } }
                isVisible = true
            }
        }
        try {
            waitFor("record")
            window.pressEscape()
            waitFor("list")
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    private companion object {
        const val OFF_SCREEN = -10_000
    }
}
