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
            statusBarStyle = barStyle(Color.Transparent, dark),
            // Android 10 and later draw their own scrim behind the buttons; older versions show this color.
            navigationBarStyle = barStyle(if (dark) Color.Black.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.9f), dark),
        )
        onDispose { }
    }
}

private fun barStyle(scrim: Color, dark: Boolean) = SystemBarStyle.auto(scrim.toArgb(), scrim.toArgb()) { dark }
