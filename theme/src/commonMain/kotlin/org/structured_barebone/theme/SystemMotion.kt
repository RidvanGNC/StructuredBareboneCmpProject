package org.structured_barebone.theme

import androidx.compose.runtime.Composable

/** The "reduce motion" setting of the system; false where it cannot be read (see `theme/README.md`). */
@Composable
internal expect fun systemReducesMotion(): Boolean
