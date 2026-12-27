package org.structured_barebone.packages.device

import android.content.ClipData
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.toClipEntry

internal actual fun defaultDeviceName(): String {
    val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    return if (Build.MODEL.startsWith(maker, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
}

/** Android 13 and later hide the text in the preview they show after copying. */
internal actual fun secretClipEntry(text: String): ClipEntry {
    val data = ClipData.newPlainText(null, text)
    // The value of ClipDescription.EXTRA_IS_SENSITIVE, which older versions do not have.
    data.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    return data.toClipEntry()
}
