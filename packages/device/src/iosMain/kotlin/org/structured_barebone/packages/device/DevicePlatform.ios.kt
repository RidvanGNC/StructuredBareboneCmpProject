package org.structured_barebone.packages.device

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import platform.UIKit.UIDevice

// Compiled by the `ios` CI job, but no test runs it.
internal actual fun defaultDeviceName(): String = UIDevice.currentDevice.model

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun secretClipEntry(text: String): ClipEntry = ClipEntry.withPlainText(text)
