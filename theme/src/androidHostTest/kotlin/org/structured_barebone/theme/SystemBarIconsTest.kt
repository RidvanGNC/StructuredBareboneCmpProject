package org.structured_barebone.theme

import androidx.activity.SystemBarStyle
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertTrue

class SystemBarIconsTest {
    /**
     * Android 7 always draws white navigation icons, and `enableEdgeToEdge` puts the dark scrim behind them there,
     * even in the light theme. The style has no public getter for it.
     */
    @Test
    fun the_dark_scrim_stays_dark_in_the_light_theme() = listOf(false, true).forEach { dark ->
        val field = SystemBarStyle::class.java.getDeclaredField("darkScrim").apply { isAccessible = true }
        val scrim = Color(field.getInt(navigationBarStyle(dark)))
        assertTrue(contrast(scrim.copy(alpha = 1f), Color.White) > 3f, "dark=$dark: white icons on $scrim")
    }
}
