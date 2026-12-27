package org.structured_barebone.packages.device

import androidx.compose.ui.platform.ClipEntry

/**
 * The name a new device suggests for itself: its model or system. Never the name its owner gave it, which often contains
 * the name of a person; the backend asks for none.
 */
internal expect fun defaultDeviceName(): String

/** [text] for the clipboard, marked as a secret where the system knows such a mark. */
internal expect fun secretClipEntry(text: String): ClipEntry
