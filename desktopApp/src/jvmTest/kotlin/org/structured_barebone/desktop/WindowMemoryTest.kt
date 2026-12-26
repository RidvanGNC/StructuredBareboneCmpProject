package org.structured_barebone.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.russhwolf.settings.MapSettings
import java.awt.Dimension
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowMemoryTest {
    private val settings = MapSettings()
    private val memory = WindowMemory(settings)

    private fun reopen() = WindowMemory(settings)
        .openingState(listOf(Rectangle(0, 0, 1920, 1040)), Dimension(1280, 800), Dimension(360, 480))

    private fun window(placement: WindowPlacement = WindowPlacement.Floating, x: Int = 100, width: Int = 900) =
        WindowState(placement, position = WindowPosition(x.dp, 50.dp), size = DpSize(width.dp, 700.dp))

    @Test
    fun the_last_position_and_size_come_back() {
        memory.save(window())

        val reopened = reopen()

        assertEquals(WindowPosition(100.dp, 50.dp), reopened.position)
        assertEquals(DpSize(900.dp, 700.dp), reopened.size)
        assertEquals(WindowPlacement.Floating, reopened.placement)
    }

    @Test
    fun a_maximized_window_opens_maximized_and_keeps_its_normal_bounds() {
        memory.save(window())
        memory.save(window(WindowPlacement.Maximized, x = -8, width = 1936))

        val reopened = reopen()

        assertEquals(WindowPlacement.Maximized, reopened.placement)
        assertEquals(WindowPosition(100.dp, 50.dp), reopened.position)
        assertEquals(DpSize(900.dp, 700.dp), reopened.size)
    }

    @Test
    fun a_minimized_window_changes_nothing() {
        memory.save(window())
        memory.save(window(x = -32000).apply { isMinimized = true })

        assertEquals(WindowPosition(100.dp, 50.dp), reopen().position)
    }

    @Test
    fun an_unreadable_value_means_the_start_size() {
        settings.putString("window_bounds", "10,20,wide")

        assertEquals(DpSize(1280.dp, 800.dp), reopen().size)
    }
}
