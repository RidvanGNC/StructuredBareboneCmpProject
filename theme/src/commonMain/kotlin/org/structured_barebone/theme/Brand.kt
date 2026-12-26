package org.structured_barebone.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The colors a brand chooses for one theme. Every Material role and the [ExtendedColors] derive from them. */
@Immutable
data class BrandPalette(
    /** Background of a screen. */
    val page: Color,
    /** Cards, bars, menus and dialogs on the page. */
    val surface: Color,
    /** Dividers and quiet borders. */
    val line: Color,
    val text: Color,
    /** Secondary text. */
    val muted: Color,
    val primary: Color,
    /** The primary color as text on [soft]. */
    val primaryStrong: Color,
    val onPrimary: Color,
    /** Quiet tint of the primary color, for example behind the selected menu entry. */
    val soft: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val info: Color,
    /** A filled rating star. */
    val star: Color,
)

@Immutable
data class BrandCorners(val small: Dp, val medium: Dp, val large: Dp)

/** Palette, corners and font of a product. */
@Immutable
class BrandTheme(
    val light: BrandPalette,
    val dark: BrandPalette,
    val corners: BrandCorners,
    /** Composable because fonts from Compose Resources (`FontFamily(Font(Res.font.name))`) load in a composition. */
    val fontFamily: @Composable () -> FontFamily = { FontFamily.Default },
)

/**
 * The look of this app: the only place to change when a product sets its own colors, corners or font. The values
 * are shared with the web base through `contracts/design-tokens.json`; `DesignTokensTest` keeps both equal.
 */
val AppBrand = BrandTheme(
    light = BrandPalette(
        page = Color(0xFFF4F7FB),
        surface = Color(0xFFFFFFFF),
        line = Color(0xFFD9E1EE),
        text = Color(0xFF172033),
        muted = Color(0xFF52617A),
        primary = Color(0xFF315FA8),
        primaryStrong = Color(0xFF214B8D),
        onPrimary = Color(0xFFFFFFFF),
        soft = Color(0xFFE7EFFD),
        danger = Color(0xFFB3261E),
        success = Color(0xFF1D6B3A),
        warning = Color(0xFF805000),
        info = Color(0xFF0B6470),
        star = Color(0xFFB7791F),
    ),
    dark = BrandPalette(
        page = Color(0xFF10151D),
        surface = Color(0xFF1A212C),
        line = Color(0xFF313C4D),
        text = Color(0xFFE8EDF5),
        muted = Color(0xFFA5B2C7),
        primary = Color(0xFF8DB4F2),
        primaryStrong = Color(0xFFB3CDF8),
        onPrimary = Color(0xFF10203A),
        soft = Color(0xFF22304A),
        danger = Color(0xFFF2A6A0),
        success = Color(0xFF8FD4A6),
        warning = Color(0xFFF0C36D),
        info = Color(0xFF83D0DC),
        star = Color(0xFFF5C451),
    ),
    corners = BrandCorners(small = 8.dp, medium = 12.dp, large = 16.dp),
)
