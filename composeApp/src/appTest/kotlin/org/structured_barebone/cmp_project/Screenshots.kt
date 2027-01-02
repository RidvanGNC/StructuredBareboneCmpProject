package org.structured_barebone.cmp_project

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import java.io.File
import javax.imageio.ImageIO

/** The window as the user sees it, written to `build/ui-shots`; a dialog is a root of its own on top. */
@OptIn(ExperimentalTestApi::class)
fun DesktopComposeUiTest.shot(name: String) {
    waitForIdle()
    val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
    ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", file)
}
