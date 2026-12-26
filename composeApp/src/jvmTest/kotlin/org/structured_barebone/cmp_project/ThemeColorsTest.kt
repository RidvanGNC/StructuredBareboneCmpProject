package org.structured_barebone.cmp_project

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.structured_barebone.shared.model.ThemeMode
import org.structured_barebone.theme.AppBrand
import org.structured_barebone.theme.AppTheme
import org.structured_barebone.theme.BrandCorners
import org.structured_barebone.theme.BrandTheme
import org.structured_barebone.theme.LocalExtendedColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The colors a screen really gets from [AppTheme]: none of them may be a Material default. */
@OptIn(ExperimentalTestApi::class)
class ThemeColorsTest {
    /** Every color role by name; reflection finds the roles a later Material version adds. */
    private fun ColorScheme.roles(): Map<String, Color> = ColorScheme::class.java.methods
        .filter { it.name.startsWith("get") && it.returnType == Long::class.java && it.parameterCount == 0 }
        .associate { it.name.removePrefix("get").substringBefore('-') to Color((it.invoke(this) as Long).toULong()) }

    private fun Color.isNeutral() = red == green && green == blue

    private fun defaultRoles(mode: ThemeMode, defaults: ColorScheme) = runDesktopComposeUiTest {
        var scheme: ColorScheme? = null
        setContent { AppTheme(mode = mode) { scheme = MaterialTheme.colorScheme } }
        waitForIdle()

        val roles = checkNotNull(scheme).roles()
        assertTrue(roles.size > 40, "Only ${roles.size} color roles found; the reflection is broken")
        // The danger color shared with the web happens to be Material's red.
        val chosen = setOf(AppBrand.light.danger, AppBrand.dark.danger)
        val left = defaults.roles().filter { (name, color) -> !color.isNeutral() && color !in chosen && roles[name] == color }.keys
        assertTrue(left.isEmpty(), "$mode still uses Material default colors: ${left.sorted()}")
    }

    @Test
    fun no_material_default_color_remains_in_the_light_theme() = defaultRoles(ThemeMode.LIGHT, lightColorScheme())

    @Test
    fun one_brand_value_sets_colors_corners_and_font_everywhere() = runDesktopComposeUiTest {
        val green = Color(0xFF1B7F3B)
        val brand = BrandTheme(
            light = AppBrand.light.copy(primary = green, success = green),
            dark = AppBrand.dark,
            corners = BrandCorners(small = 1.dp, medium = 2.dp, large = 3.dp),
            fontFamily = { FontFamily.Monospace },
        )
        setContent {
            AppTheme(mode = ThemeMode.LIGHT, brand = brand) {
                assertEquals(green, MaterialTheme.colorScheme.primary)
                assertEquals(green, LocalExtendedColors.current.success)
                assertEquals(RoundedCornerShape(2.dp), MaterialTheme.shapes.medium)
                assertEquals(FontFamily.Monospace, MaterialTheme.typography.bodyMedium.fontFamily)
                assertEquals(FontFamily.Monospace, MaterialTheme.typography.headlineLarge.fontFamily)
            }
        }
        waitForIdle()
    }

    @Test
    fun no_material_default_color_remains_in_the_dark_theme() = defaultRoles(ThemeMode.DARK, darkColorScheme())
}
