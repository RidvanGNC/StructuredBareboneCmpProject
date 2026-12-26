package org.structured_barebone.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Color roles that Material does not have; read them through [LocalExtendedColors]. */
@Immutable
data class ExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    /** Placeholder shapes while content loads. */
    val skeleton: Color,
    /** A filled rating star. */
    val star: Color,
)

/** The [ExtendedColors] of the current theme; provided by [AppTheme]. */
val LocalExtendedColors = staticCompositionLocalOf { AppBrand.light.extendedColors() }

/**
 * Every Material role, derived from the brand. It uses the constructor because `lightColorScheme()` fills a
 * forgotten role with Material's purple.
 */
internal fun BrandTheme.colorScheme(dark: Boolean): ColorScheme {
    val palette = if (dark) this.dark else light
    val inverse = if (dark) light else this.dark
    return ColorScheme(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.soft,
        onPrimaryContainer = palette.primaryStrong,
        inversePrimary = inverse.primary,
        secondary = palette.primaryStrong,
        onSecondary = palette.onPrimary,
        secondaryContainer = palette.soft,
        onSecondaryContainer = palette.primaryStrong,
        tertiary = palette.muted,
        onTertiary = palette.readableOn(palette.muted),
        tertiaryContainer = palette.raised(),
        onTertiaryContainer = palette.text,
        background = palette.page,
        onBackground = palette.text,
        surface = palette.page,
        onSurface = palette.text,
        surfaceVariant = palette.raised(),
        onSurfaceVariant = palette.muted,
        surfaceTint = palette.primary,
        inverseSurface = inverse.surface,
        inverseOnSurface = inverse.text,
        error = palette.danger,
        onError = palette.readableOn(palette.danger),
        errorContainer = palette.tint(palette.danger),
        onErrorContainer = palette.text,
        outline = palette.muted,
        outlineVariant = palette.line,
        scrim = Color.Black,
        surfaceBright = palette.surface,
        surfaceDim = lerp(palette.page, palette.line, HALF),
        surfaceContainerLowest = palette.surface,
        surfaceContainerLow = palette.surface,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surface,
        surfaceContainerHighest = palette.raised(),
        // The "fixed" roles keep one color in both themes, so they always come from the light palette.
        primaryFixed = light.soft,
        primaryFixedDim = this.dark.primaryStrong,
        onPrimaryFixed = light.text,
        onPrimaryFixedVariant = light.primaryStrong,
        secondaryFixed = light.soft,
        secondaryFixedDim = this.dark.primaryStrong,
        onSecondaryFixed = light.text,
        onSecondaryFixedVariant = light.primaryStrong,
        tertiaryFixed = light.raised(),
        tertiaryFixedDim = light.line,
        onTertiaryFixed = light.text,
        onTertiaryFixedVariant = light.muted,
    )
}

internal fun BrandPalette.extendedColors() = ExtendedColors(
    success = success,
    onSuccess = readableOn(success),
    successContainer = tint(success),
    onSuccessContainer = text,
    warning = warning,
    onWarning = readableOn(warning),
    warningContainer = tint(warning),
    onWarningContainer = text,
    info = info,
    onInfo = readableOn(info),
    infoContainer = tint(info),
    onInfoContainer = text,
    skeleton = line,
    star = star,
)

/** WCAG contrast ratio, from 1 (equal) to 21 (black on white). */
internal fun contrast(first: Color, second: Color): Float {
    val (darker, lighter) = listOf(first.luminance(), second.luminance()).sorted()
    return (lighter + 0.05f) / (darker + 0.05f)
}

/** The surface or the text color, whichever reads better on [background]. */
private fun BrandPalette.readableOn(background: Color): Color =
    if (contrast(surface, background) >= contrast(text, background)) surface else text

/** A quiet background in the hue of [color]. */
private fun BrandPalette.tint(color: Color): Color = lerp(surface, color, 0.16f)

/** A neutral step above the plain surface. */
private fun BrandPalette.raised(): Color = lerp(surface, line, HALF)

private const val HALF = 0.5f
