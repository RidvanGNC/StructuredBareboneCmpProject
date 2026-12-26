package org.structured_barebone.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** `contracts/design-tokens.json` is the table shared with the web base; the code must say the same. */
class DesignTokensTest {
    private val table = Json.parseToJsonElement(File("../contracts/design-tokens.json").readText()).jsonObject

    /** What only Compose has, or has with another value on purpose. */
    private val composeOnly = table.getValue("compose").jsonObject

    private fun colors(theme: String): Map<String, String> = listOf(table, composeOnly)
        .flatMap { it.getValue("colors").jsonObject.entries }
        .associate { (name, value) -> name to value.jsonObject.getValue(theme).jsonPrimitive.content }

    private fun JsonObject.sizes(): Map<String, Dp> = mapValues { (_, value) -> value.jsonPrimitive.float.dp }

    private fun Color.hex() = "#%06x".format(toArgb() and 0xFFFFFF)

    private fun BrandPalette.byName() = mapOf(
        "page" to page,
        "surface" to surface,
        "line" to line,
        "text" to text,
        "muted" to muted,
        "primary" to primary,
        "primary-strong" to primaryStrong,
        "on-primary" to onPrimary,
        "soft" to soft,
        "danger" to danger,
        "success" to success,
        "warning" to warning,
        "info" to info,
        "star" to star,
    ).mapValues { it.value.hex() }

    @Test
    fun the_palette_matches_the_table() {
        assertEquals(colors("light"), AppBrand.light.byName())
        assertEquals(colors("dark"), AppBrand.dark.byName())
    }

    @Test
    fun the_sizes_match_the_table() {
        val corners = AppBrand.corners
        // A pill is `CircleShape` in Compose and needs no size.
        val radius = table.getValue("radius").jsonObject.sizes() - "pill"
        assertEquals(radius, mapOf("sm" to corners.small, "md" to corners.medium, "lg" to corners.large))
        val breakpoints = table.getValue("breakpoints").jsonObject.getValue("compose").jsonObject.sizes()
        assertEquals(breakpoints, mapOf("medium" to Breakpoints.medium, "expanded" to Breakpoints.expanded))
        val contentWidth = table.getValue("contentWidth").jsonObject.sizes() + composeOnly.getValue("contentWidth").jsonObject.sizes()
        assertEquals(
            contentWidth,
            mapOf("narrow" to AppLayout.formMaxWidth, "normal" to AppLayout.contentMaxWidth, "wide" to AppLayout.wideContentMaxWidth),
        )
        assertEquals(table.getValue("touch").jsonObject.sizes().getValue("compose"), AppLayout.minTouchTarget)
    }
}
