package org.structured_barebone.packages.device

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import platform.UIKit.UIDevice

// Unverified: compiled only; iOS cannot be run on the development machine used for this template.
internal actual fun defaultDeviceName(): String = UIDevice.currentDevice.model

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun secretClipEntry(text: String): ClipEntry = ClipEntry.withPlainText(text)
