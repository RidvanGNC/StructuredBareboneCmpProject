package org.structured_barebone.packages.device

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import java.awt.datatransfer.StringSelection

internal actual fun defaultDeviceName(): String = System.getProperty("os.name").orEmpty()

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun secretClipEntry(text: String): ClipEntry = ClipEntry(StringSelection(text))
