# Theme and design tokens

`theme` owns the look of the app: the brand (`AppBrand`), the design tokens (`Spacing`, `IconSize`, `LineWidth`,
`Elevation`, `AppLayout`, `Breakpoints`), the Material 3 theme (`AppTheme`, light/dark/system) and the
window width class (`LayoutSize`, read through `LocalLayoutSize`).

This is the only module where raw `dp` and `sp` numbers, `Color(0x…)`, `fontSize`, `FontWeight` and
`RoundedCornerShape` may appear. Every other module uses the tokens, `MaterialTheme.colorScheme`,
`MaterialTheme.typography` and `MaterialTheme.shapes`; `StyleRulesTest` in `composeApp` fails otherwise and
has no exception list.

## Brand

A product changes its look in one place, `AppBrand` in `Brand.kt`: the light and dark palette, the corners and
the font. `ColorRoles.kt` derives every Material color role from it, so no Material default (purple) is left;
`ThemeColorsTest` in `composeApp` checks that and `ContrastTest` checks that text stays readable (WCAG AA) with
the new values. Roles that Material does not have come from `LocalExtendedColors.current`: `success`, `warning`,
`info` (each with `on…` and `…Container`), `skeleton` and `star`.

The values are shared with the web base through `contracts/design-tokens.json`; change them there too, or
`DesignTokensTest` fails. A font from Compose Resources needs `libs.compose.components.resources` in this
module; `fontFamily` is composable so that it can load it.

On Android the icons of the status and navigation bar follow the theme chosen in the app. On iOS the status bar
still follows the theme of the device.

## Window widths

| Class | Width | Layout |
|---|---|---|
| `Compact` | below 600 | bottom bar, one pane |
| `Medium` | 600 to 839 | side rail, one pane |
| `Expanded` | 840 and more | side rail, list and detail side by side (`LayoutSize.showsTwoPanes`) |

The web base changes at 640 and 768. The difference is deliberate: Compose follows the Material window classes.
Content is limited to `AppLayout.contentMaxWidth` (text and settings), `formMaxWidth` or `wideContentMaxWidth`
(grids and dashboards).

## Reduced motion

`LocalReduceMotion.current` is true when the user asked the system for less motion; decorative animations then
stand still.

| Platform | Source | Follows a change while the app runs |
|---|---|---|
| Android | "Remove animations" (animator duration scale 0) | yes |
| iOS | "Reduce Motion" | yes |
| Windows | "Animation effects" | no, read when the window opens |
| macOS, Linux | not supported, always false | |
