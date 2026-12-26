package org.structured_barebone.theme

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

@Composable
internal actual fun SystemBarIcons(dark: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    DisposableEffect(activity, dark) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.Transparent.toArgb(), Color.Transparent.toArgb()) { dark },
            navigationBarStyle = navigationBarStyle(dark),
        )
        onDispose { }
    }
}

/**
 * Android 10 and later draw their own scrim behind the buttons; older versions show these colors. Android 7 shows
 * the dark one in both themes, because its navigation icons are always white.
 */
internal fun navigationBarStyle(dark: Boolean) =
    SystemBarStyle.auto(Color.White.copy(alpha = 0.9f).toArgb(), Color.Black.copy(alpha = 0.5f).toArgb()) { dark }
