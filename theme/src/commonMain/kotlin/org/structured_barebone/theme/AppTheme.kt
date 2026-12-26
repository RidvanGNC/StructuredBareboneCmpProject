package org.structured_barebone.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import org.structured_barebone.shared.model.ThemeMode

/**
 * The app theme: Material 3 colors, typography and shapes derived from [brand], the [LocalExtendedColors], the
 * [LocalLayoutSize] of the window and the user's [LocalReduceMotion] setting. The icons of the system bars follow
 * [mode] too, not the theme of the device.
 */
@Composable
fun AppTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    brand: BrandTheme = AppBrand,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = remember(brand, dark) { brand.colorScheme(dark) }
    val extendedColors = remember(brand, dark) { (if (dark) brand.dark else brand.light).extendedColors() }
    val fontFamily = brand.fontFamily()

    SystemBarIcons(dark)
    MaterialTheme(
        colorScheme = colors,
        typography = remember(fontFamily) { Typography().withFont(fontFamily) },
        shapes = remember(brand) { brand.corners.shapes() },
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalLayoutSize provides layoutSizeFor(maxWidth),
                    LocalExtendedColors provides extendedColors,
                    LocalReduceMotion provides systemReducesMotion(),
                    content = content,
                )
            }
        }
    }
}

private fun BrandCorners.shapes() = Shapes(
    extraSmall = RoundedCornerShape(small),
    small = RoundedCornerShape(small),
    medium = RoundedCornerShape(medium),
    large = RoundedCornerShape(large),
    extraLarge = RoundedCornerShape(large),
)

private fun Typography.withFont(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)
