package org.structured_barebone.desktop

import org.structured_barebone.data.client.AppLog
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** What a start of the app has to do. */
enum class Start {
    /** Open the window: no other process of this app runs. */
    OPEN_WINDOW,

    /** End: the open window is in front and has the link. */
    HANDED_OVER,

    /** Tell the user and end: another process has the data of the app, but its window does not answer. */
    NO_ANSWER,
}

/**
 * Lets only one process per application id and user account work with the data of the app. Two of them would share one
 * session, and the server ends a session whose refresh token is used twice.
 *
 * The process with the window holds the lock of a file until it ends. The system releases the lock, so a crash leaves
 * nothing behind that matters. The file lies beside [directory], the data folder, and not in it: on the first start the
 * storage must not find a folder yet.
 *
 * @param answerTime how long a start waits for the window, which may still be opening or closing.
 */
class SingleWindow(
    private val directory: File,
    private val handover: LinkHandover,
    private val answerTime: Duration = 10.seconds,
) {
    /** Passes [link], if any, to the open window or finds out that there is none. */
    fun start(link: String?): Start {
        val end = TimeSource.Monotonic.markNow() + answerTime
        while (true) {
            if (handover.passOn(link, end)) return Start.HANDED_OVER
            if (lock()) return Start.OPEN_WINDOW
            if (end.hasPassedNow()) return Start.NO_ANSWER
            Thread.sleep(RETRY.inWholeMilliseconds)
        }
    }

    /** Also true when files cannot be locked here at all: the app is then better open twice than not at all. */
    private fun lock(): Boolean = try {
        directory.parentFile.mkdirs()
        // No application id begins with a dot, so this is never the folder of another product.
        val file = File(directory.parentFile, ".${directory.name}.lock")
        val channel = FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val locked = channel.tryLock() != null
        if (locked) heldUntilExit = channel else channel.close()
        locked
    } catch (e: IOException) {
        AppLog.w("The app cannot make sure that it is open only once", e)
        true
    }

    private companion object {
        val RETRY = 100.milliseconds

        /** The garbage collector closes a channel that nobody refers to, which would release the lock. */
        var heldUntilExit: FileChannel? = null
    }
}
