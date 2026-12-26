package org.structured_barebone.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.russhwolf.settings.Settings
import java.awt.Dimension
import java.awt.Rectangle
import kotlin.math.roundToInt

/** Remembers the last position and size of the window, and whether it was maximized, in the app preferences. */
class WindowMemory(private val settings: Settings) {
    /** The state the window opens with; see [openingBounds]. */
    fun openingState(screens: List<Rectangle>, startSize: Dimension, minSize: Dimension): WindowState {
        val bounds = openingBounds(savedBounds(), screens, startSize, minSize)
        return WindowState(
            placement = if (settings.getBoolean(KEY_MAXIMIZED, false)) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = WindowPosition(bounds.x.dp, bounds.y.dp),
            size = DpSize(bounds.width.dp, bounds.height.dp),
        )
    }

    /** Bounds are kept only from a normal window, so leaving "maximized" returns to the size before it. */
    fun save(state: WindowState) {
        if (state.isMinimized) return
        settings.putBoolean(KEY_MAXIMIZED, state.placement == WindowPlacement.Maximized)
        if (state.placement != WindowPlacement.Floating) return
        val numbers = listOf(state.position.x, state.position.y, state.size.width, state.size.height)
        settings.putString(KEY_BOUNDS, numbers.joinToString(",") { it.value.roundToInt().toString() })
    }

    private fun savedBounds(): Rectangle? {
        val numbers = settings.getStringOrNull(KEY_BOUNDS)?.split(",")?.mapNotNull(String::toIntOrNull) ?: return null
        if (numbers.size != 4) return null
        val (x, y, width, height) = numbers
        return Rectangle(x, y, width, height)
    }

    private companion object {
        const val KEY_BOUNDS = "window_bounds"
        const val KEY_MAXIMIZED = "window_maximized"
    }
}
