package org.structured_barebone.theme

import androidx.compose.runtime.Composable

/**
 * Makes the status and navigation bar icons readable on the theme the user chose in the app. Only Android needs
 * it: the desktop has no system bars, and on iOS the status bar still follows the device theme.
 */
@Composable
internal expect fun SystemBarIcons(dark: Boolean)
