package org.structured_barebone.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.ptr.IntByReference

/** Windows only ("Animation effects" in the accessibility settings), read when the window opens. */
@Composable
internal actual fun systemReducesMotion(): Boolean = remember { windowsAnimationsOff() }

/** False on other systems and when the setting cannot be read: motion is then shown as designed. */
internal fun windowsAnimationsOff(): Boolean = Platform.isWindows() && runCatching {
    val enabled = IntByReference(1)
    Native.load("user32", User32Settings::class.java)
        .SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, enabled, 0) && enabled.value == 0
}.getOrDefault(false)

private interface User32Settings : Library {
    @Suppress("FunctionName")
    fun SystemParametersInfoW(action: Int, parameter: Int, value: IntByReference, winIni: Int): Boolean
}

private const val SPI_GETCLIENTAREAANIMATION = 0x1042
