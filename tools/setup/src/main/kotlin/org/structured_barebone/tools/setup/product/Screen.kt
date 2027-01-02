package org.structured_barebone.tools.setup.product

import org.jline.terminal.Attributes
import org.jline.terminal.Terminal
import org.jline.terminal.TerminalBuilder
import java.io.Console

sealed interface Key {
    enum class Special : Key { UP, DOWN, ENTER, ESCAPE, BACKSPACE, DELETE, CANCEL }

    data class Typed(val char: Char) : Key
}

/** What the [Menu] draws on and reads keys from. */
interface Screen : AutoCloseable {
    val width: Int
    val height: Int

    /** False when the user does not want colors (`NO_COLOR`). */
    val colors: Boolean

    /** Replaces everything on the screen. */
    fun draw(lines: List<String>)

    /** Waits for a key; null means that the size has changed and the page has to be drawn again. */
    fun read(): Key?
}

/** The real terminal, on a page of its own: closing it gives back what was on the screen before. */
class TerminalScreen private constructor(private val terminal: Terminal) : Screen {
    private val before: Attributes = terminal.enterRawMode()
    private val restore = Thread(::leave)
    private var left = false
    private var drawn = 0 to 0

    override val colors = System.getenv("NO_COLOR").isNullOrEmpty()
    override val width get() = terminal.size.columns.takeIf { it > 0 } ?: 80
    override val height get() = terminal.size.rows.takeIf { it > 0 } ?: 24

    init {
        // Ctrl+C arrives as a key, so the terminal is never left half drawn.
        terminal.attributes = terminal.attributes.apply { setLocalFlag(Attributes.LocalFlag.ISIG, false) }
        Runtime.getRuntime().addShutdownHook(restore)
        // A page of its own, no cursor, and a line that is too long is cut instead of moving the others down.
        write("$ESC[?1049h$ESC[?25l$ESC[?7l")
    }

    override fun draw(lines: List<String>) {
        drawn = width to height
        write(lines.take(height).joinToString("$ESC[K\r\n", prefix = "$ESC[H", postfix = "$ESC[K$ESC[J"))
    }

    override fun read(): Key? {
        while (true) {
            when (val code = terminal.reader().read(POLL_MILLIS)) {
                NOTHING -> if (drawn != width to height) return null
                END, 3 -> return Key.Special.CANCEL
                10, 13 -> return Key.Special.ENTER
                8, 127 -> return Key.Special.BACKSPACE
                27 -> readSequence()?.let { return it }
                else -> if (code >= 32) return Key.Typed(code.toChar())
            }
        }
    }

    /** An arrow key arrives as ESC and more characters right behind it; the Esc key comes alone. Unknown keys are null. */
    private fun readSequence(): Key? {
        val start = terminal.reader().read(SEQUENCE_MILLIS)
        if (start == NOTHING) return Key.Special.ESCAPE
        if (start != '['.code && start != 'O'.code) return null
        val sequence = StringBuilder()
        while (true) {
            val code = terminal.reader().read(SEQUENCE_MILLIS)
            if (code < 0) return null
            sequence.append(code.toChar())
            if (code in 0x40..0x7E) break
        }
        return when (sequence.toString()) {
            "A" -> Key.Special.UP
            "B" -> Key.Special.DOWN
            "3~" -> Key.Special.DELETE
            else -> null
        }
    }

    private fun write(text: String) {
        terminal.writer().print(text)
        terminal.flush()
    }

    @Synchronized
    private fun leave() {
        if (left) return
        left = true
        write("$ESC[?7h$ESC[?25h$ESC[?1049l")
        terminal.attributes = before
        terminal.close()
    }

    override fun close() {
        leave()
        runCatching { Runtime.getRuntime().removeShutdownHook(restore) }
    }

    companion object {
        private const val ESC = "\u001B"
        private const val POLL_MILLIS = 200L
        private const val SEQUENCE_MILLIS = 50L
        private const val END = -1
        private const val NOTHING = -2

        /** False in a script, in the CI and where input or output goes to a file. */
        fun isInteractive(): Boolean {
            val console = System.console() ?: return false
            // Since Java 22 there is a console without a terminal too, and a method that tells.
            val isTerminal = Console::class.java.methods.firstOrNull { it.name == "isTerminal" }?.invoke(console) as? Boolean ?: true
            return isTerminal && System.getenv("TERM") != "dumb"
        }

        /** Null where a menu cannot be drawn; the questions are then asked line by line. */
        fun open(): Screen? {
            if (!isInteractive()) return null
            val terminal = runCatching { TerminalBuilder.builder().system(true).dumb(false).build() }.getOrNull() ?: return null
            if (terminal.type.startsWith(Terminal.TYPE_DUMB)) return null.also { terminal.close() }
            return TerminalScreen(terminal)
        }
    }
}
