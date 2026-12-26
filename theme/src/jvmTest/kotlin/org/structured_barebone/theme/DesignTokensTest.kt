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

    private fun colors(theme: String): Map<String, String> = table.getValue("colors").jsonObject
        .mapValues { (_, value) -> value.jsonObject.getValue(theme).jsonPrimitive.content }

    private fun JsonObject.sizes(): Map<String, Dp> = mapValues { (_, value) -> value.jsonPrimitive.float.dp }

    private fun composeSizes(group: String) = table.getValue(group).jsonObject.getValue("compose").jsonObject.sizes()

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
        assertEquals(table.getValue("corners").jsonObject.sizes(), mapOf("sm" to corners.small, "md" to corners.medium, "lg" to corners.large))
        assertEquals(composeSizes("breakpoints"), mapOf("medium" to Breakpoints.medium, "expanded" to Breakpoints.expanded))
        assertEquals(
            composeSizes("content-width"),
            mapOf("form" to AppLayout.formMaxWidth, "content" to AppLayout.contentMaxWidth, "wide" to AppLayout.wideContentMaxWidth),
        )
    }
}
