package org.structured_barebone.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.cmp_project.App
import org.structured_barebone.cmp_project.openLink
import org.structured_barebone.cmp_project.startApp
import org.structured_barebone.data.client.AppInfo
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import javax.swing.SwingUtilities

/** @param args the link that Windows started the app with, if any. */
fun main(args: Array<String>) {
    val app = AppProperties.load()
    val link = args.firstOrNull().takeIf { app.linkScheme != null }
    val handover = LinkHandover(app.identity.dataDirectory)
    if (link != null && handover.passOn(link)) return
    AppInfo.version = app.version
    startApp(config = app.config()) {
        modules(module { single { app.identity } })
    }
    link?.let(::openLink)
    val windowMemory = WindowMemory(KoinPlatform.getKoin().get())
    val icon = loadWindowIcon()

    application {
        val state = remember { windowMemory.openingState(usableScreens(), app.windowSize, app.windowMinSize) }
        Window(
            onCloseRequest = {
                windowMemory.save(state)
                exitApplication()
            },
            state = state,
            title = app.name,
            icon = icon,
        ) {
            LaunchedEffect(Unit) { limitContentSize(app.windowMinSize) }
            if (app.linkScheme != null) LaunchedEffect(Unit) {
                handover.listen { later ->
                    SwingUtilities.invokeLater {
                        openLink(later)
                        state.isMinimized = false
                        window.toFront()
                    }
                }
            }
            LaunchedEffect(state) {
                // Saved once the window rests: placement and size do not change at the same moment.
                snapshotFlow { listOf(state.placement, state.position, state.size) }.collectLatest {
                    delay(WINDOW_REST_MILLIS)
                    windowMemory.save(state)
                }
            }
            App()
        }
    }
}

/** AWT counts the window frame as part of the minimum size; the layout needs [size] inside the frame. */
private fun FrameWindowScope.limitContentSize(size: Dimension) {
    val frame = window.insets
    window.minimumSize = Dimension(size.width + frame.left + frame.right, size.height + frame.top + frame.bottom)
}

/** Screen areas without task bars, the primary screen first. */
private fun usableScreens(): List<Rectangle> {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val primary = environment.defaultScreenDevice
    return (listOf(primary) + (environment.screenDevices.toList() - primary)).map { device ->
        val configuration = device.defaultConfiguration
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration)
        with(configuration.bounds) {
            Rectangle(x + insets.left, y + insets.top, width - insets.left - insets.right, height - insets.top - insets.bottom)
        }
    }
}

private const val WINDOW_REST_MILLIS = 300L
