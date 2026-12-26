package org.structured_barebone.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertTrue

/** WCAG AA: 4.5 for text, 3 for shapes and field borders that carry meaning. */
class ContrastTest {
    private fun check(minimum: Float, pairs: Map<String, Pair<Color, Color>>) {
        val low = pairs.mapValues { (_, pair) -> contrast(pair.first, pair.second) }.filter { it.value < minimum }
        assertTrue(low.isEmpty(), "Contrast below $minimum: $low")
    }

    private fun ColorScheme.surfaces() = mapOf(
        "background" to background,
        "surface" to surface,
        "surfaceVariant" to surfaceVariant,
        "surfaceBright" to surfaceBright,
        "surfaceDim" to surfaceDim,
        "surfaceContainerLowest" to surfaceContainerLowest,
        "surfaceContainerLow" to surfaceContainerLow,
        "surfaceContainer" to surfaceContainer,
        "surfaceContainerHigh" to surfaceContainerHigh,
        "surfaceContainerHighest" to surfaceContainerHighest,
    )

    private fun ColorScheme.textPairs() = mapOf(
        "onPrimary" to (onPrimary to primary),
        "onPrimaryContainer" to (onPrimaryContainer to primaryContainer),
        "onSecondary" to (onSecondary to secondary),
        "onSecondaryContainer" to (onSecondaryContainer to secondaryContainer),
        "onTertiary" to (onTertiary to tertiary),
        "onTertiaryContainer" to (onTertiaryContainer to tertiaryContainer),
        "onError" to (onError to error),
        "onErrorContainer" to (onErrorContainer to errorContainer),
        "inverseOnSurface" to (inverseOnSurface to inverseSurface),
        "inversePrimary" to (inversePrimary to inverseSurface),
        "onPrimaryFixed" to (onPrimaryFixed to primaryFixed),
        "onPrimaryFixed on dim" to (onPrimaryFixed to primaryFixedDim),
        "onPrimaryFixedVariant" to (onPrimaryFixedVariant to primaryFixed),
        "onPrimaryFixedVariant on dim" to (onPrimaryFixedVariant to primaryFixedDim),
        "onSecondaryFixed" to (onSecondaryFixed to secondaryFixed),
        "onSecondaryFixed on dim" to (onSecondaryFixed to secondaryFixedDim),
        "onSecondaryFixedVariant" to (onSecondaryFixedVariant to secondaryFixed),
        "onSecondaryFixedVariant on dim" to (onSecondaryFixedVariant to secondaryFixedDim),
        "onTertiaryFixed" to (onTertiaryFixed to tertiaryFixed),
        "onTertiaryFixed on dim" to (onTertiaryFixed to tertiaryFixedDim),
        "onTertiaryFixedVariant" to (onTertiaryFixedVariant to tertiaryFixed),
        "onTertiaryFixedVariant on dim" to (onTertiaryFixedVariant to tertiaryFixedDim),
    )

    @Test
    fun text_is_readable_in_both_themes() = listOf(false, true).forEach { dark ->
        val scheme = AppBrand.colorScheme(dark)
        val extended = (if (dark) AppBrand.dark else AppBrand.light).extendedColors()
        val onSurfaces = scheme.surfaces().flatMap { (name, surface) ->
            listOf(
                "onSurface on $name" to (scheme.onSurface to surface),
                "onSurfaceVariant on $name" to (scheme.onSurfaceVariant to surface),
                "primary on $name" to (scheme.primary to surface),
                "error on $name" to (scheme.error to surface),
            )
        }
        val extendedPairs = mapOf(
            "onSuccess" to (extended.onSuccess to extended.success),
            "onSuccessContainer" to (extended.onSuccessContainer to extended.successContainer),
            "onWarning" to (extended.onWarning to extended.warning),
            "onWarningContainer" to (extended.onWarningContainer to extended.warningContainer),
            "onInfo" to (extended.onInfo to extended.info),
            "onInfoContainer" to (extended.onInfoContainer to extended.infoContainer),
            "info on background" to (extended.info to scheme.background),
            "info on card" to (extended.info to scheme.surfaceContainer),
            "success on background" to (extended.success to scheme.background),
            "success on card" to (extended.success to scheme.surfaceContainer),
            "warning on background" to (extended.warning to scheme.background),
            "warning on card" to (extended.warning to scheme.surfaceContainer),
        )
        check(4.5f, scheme.textPairs() + onSurfaces + extendedPairs)
    }

    @Test
    fun borders_and_stars_are_visible_in_both_themes() = listOf(false, true).forEach { dark ->
        val scheme = AppBrand.colorScheme(dark)
        val star = (if (dark) AppBrand.dark else AppBrand.light).star
        check(3f, scheme.surfaces().filterKeys { it in setOf("background", "surfaceContainer") }.flatMap { (name, surface) ->
            listOf("outline on $name" to (scheme.outline to surface), "star on $name" to (star to surface))
        }.toMap())
    }
}
