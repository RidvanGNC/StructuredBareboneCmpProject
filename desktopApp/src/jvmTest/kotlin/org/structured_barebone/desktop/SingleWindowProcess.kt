package org.structured_barebone.desktop

import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds

/** What the window of a process of [SingleWindowTest] does when a later start reaches it. */
enum class Window {
    ANSWERS,

    /** As when the user interface hangs. */
    HANGS,

    /** The user has just closed it; the process ends a moment later. */
    CLOSES,

    /** It takes a second until it is open. */
    OPENS_SLOWLY,
}

/**
 * The start of the app in a process of its own, with a printed line in place of the window.
 *
 * @param args the data folder, the milliseconds to wait for an answer, a [Window], and the link if there is one.
 */
fun main(args: Array<String>) {
    val directory = File(args[0])
    val handover = LinkHandover(directory)
    val start = SingleWindow(directory, handover, args[1].toLong().milliseconds).start(args.getOrNull(3))
    println(start)
    if (start != Start.OPEN_WINDOW) return
    val window = Window.valueOf(args[2])
    val asked = CountDownLatch(1)
    if (window == Window.OPENS_SLOWLY) Thread.sleep(1_000)
    handover.listen { link ->
        println("asked: $link")
        asked.countDown()
        if (window == Window.HANGS) Thread.sleep(Long.MAX_VALUE)
        window != Window.CLOSES
    }
    // The lock must not go with an object that nobody refers to any more.
    System.gc()
    println("listens")
    if (window == Window.CLOSES) {
        asked.await()
        Thread.sleep(500)
        exitProcess(0)
    }
    Thread.sleep(Long.MAX_VALUE)
}
