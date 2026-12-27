package org.structured_barebone.desktop

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.structured_barebone.desktop.resources.Res
import org.structured_barebone.desktop.resources.already_open_message
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.UIManager

/** Why a start of the app did not show its window ([Start.NO_ANSWER]), in the language of the process. */
fun alreadyOpenMessage(appName: String): String = runBlocking { getString(Res.string.already_open_message, appName) }

/** Shows [alreadyOpenMessage] until the user closes it. A plain dialog: this process must not open the data of the app. */
fun showAlreadyOpen(appName: String) {
    // With some graphics drivers Swing draws an empty window through Direct3D. Read once, before the first window.
    System.setProperty("sun.java2d.d3d", "false")
    SwingUtilities.invokeAndWait {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        JOptionPane.showMessageDialog(null, alreadyOpenMessage(appName), appName, JOptionPane.WARNING_MESSAGE)
    }
}
