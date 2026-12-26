package org.structured_barebone.theme

import androidx.compose.runtime.staticCompositionLocalOf

/** True when the user asked the system for less motion: decorative animations stand still. Provided by [AppTheme]. */
val LocalReduceMotion = staticCompositionLocalOf { false }
