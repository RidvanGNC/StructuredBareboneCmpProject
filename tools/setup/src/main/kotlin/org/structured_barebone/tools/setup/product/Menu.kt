package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.SetupError

/** One answer to pick, and what it means. */
class Choice(val value: String, val label: String, val detail: String = "")

/**
 * How the [Menu] shows a question.
 *
 * @property choices null for an answer to type.
 * @property many several choices at once; the value has them separated by commas.
 */
class MenuPage(val title: String, val label: String, val help: String, val choices: List<Choice>? = null, val many: Boolean = false) {
    fun describe(value: String): String =
        if (choices == null) value.ifEmpty { "None" }
        else value.split(',').mapNotNull { one -> choices.firstOrNull { it.value == one }?.label }.joinToString().ifEmpty { "None" }
}

/**
 * Asks the questions one page after the other, with the arrow keys and a way back.
 *
 * @param dryRun nothing will be written, and the last page says so.
 */
class Menu(private val screen: Screen, private val logo: Logo?, private val dryRun: Boolean = false) {
    /** The user is done with the menu and wants nothing. */
    private class Cancelled : Exception()

    /** What a page holds when the user leaves it: with Enter it [isGiven], with Esc it is only where they stopped. */
    private class Answer(val value: String, val isGiven: Boolean)

    /**
     * @param given answers the user has already put on the command line; they are not asked.
     * @param questions all questions, with the defaults that fit the answers so far.
     * @return an answer to every question, or null when the user gives up.
     */
    fun ask(given: Map<String, String>, questions: (Map<String, String>) -> List<Question>): Map<String, String>? = try {
        askAll(given, questions)
    } catch (_: Cancelled) {
        null
    }

    private fun askAll(given: Map<String, String>, questions: (Map<String, String>) -> List<Question>): Map<String, String> {
        welcome()
        val answers = ArrayDeque<Pair<String, String>>()
        // What the user changed stays when they go back; a default is made again, because it may depend on what they change.
        val changed = mutableMapOf<String, String>()
        while (true) {
            val known = given + answers
            val open = questions(known).filter { it.key !in given }
            val question = open.getOrNull(answers.size)
            val summary = open.take(answers.size).zip(answers) { asked, (_, value) -> asked.page.label to asked.page.describe(value) }
            if (question == null) {
                if (confirm(summary)) return known
                if (answers.isEmpty()) welcome() else answers.removeLast()
                continue
            }
            val answer = page(question, "Question ${answers.size + 1}/${open.size}", summary, changed[question.key] ?: question.default)
            val isDefault = answer.value in setOf(question.default, read(question, question.default).getOrNull())
            if (isDefault || answer.value.isBlank() && !answer.isGiven) changed -= question.key else changed[question.key] = answer.value
            when {
                answer.isGiven -> answers.addLast(question.key to answer.value)
                answers.isEmpty() -> welcome()
                else -> answers.removeLast()
            }
        }
    }

    private fun welcome() {
        while (true) {
            val text = listOf("", "  ${bold(TITLE)}") +
                wrap("A few questions, then a new Kotlin Multiplatform app of your own in a new folder.").map { "  $it" } +
                wrap("Not sure? Press Enter: the recommended answer is already selected.").map { "  $it" } +
                listOf("", "  ${keys("Enter" to "start", "Esc" to "quit")}")
            val fits = logo != null && screen.colors && !IS_APPLE_TERMINAL && screen.width >= logo.width + 4 && screen.height > logo.height + text.size + 1
            screen.draw((if (fits) listOf("") + logo!!.lines().map { "  $it" } else emptyList()) + text)
            when (next()) {
                Key.Special.ENTER -> return
                Key.Special.ESCAPE -> throw Cancelled()
                else -> {}
            }
        }
    }

    private fun confirm(summary: List<Pair<String, String>>): Boolean {
        val page = MenuPage(
            if (dryRun) "Ready. Show what would be written?" else "Ready. Create the app?", "", "Nothing has been written so far.",
            listOf(if (dryRun) Choice("create", "Show", "Writes nothing (--dry-run)") else Choice("create", "Create", "Writes the new folder"), Choice("back", "Back", "Change an answer"), Choice("quit", "Quit", "Writes nothing")),
        )
        val answer = page(Question("", "", "create", { it }, page), "Summary", summary, "create")
        if (answer.isGiven && answer.value == "quit") throw Cancelled()
        return answer.isGiven && answer.value == "create"
    }

    private fun page(question: Question, step: String, summary: List<Pair<String, String>>, start: String): Answer {
        val choices = question.page.choices ?: return typed(question, step, summary, start)
        return picked(question, choices, step, summary, start)
    }

    private fun picked(question: Question, choices: List<Choice>, step: String, summary: List<Pair<String, String>>, start: String): Answer {
        val many = question.page.many
        val checked = (if (many) read(question, start).getOrDefault(start) else start).split(',').toMutableSet()
        var selected = if (many) 0 else choices.indexOfFirst { it.value == start }.coerceAtLeast(0)
        var error: String? = null
        fun value() = if (many) choices.map { it.value }.filter { it in checked }.joinToString(",") else choices[selected].value
        while (true) {
            val body = choiceLines(choices, selected, checked.takeIf { many }) + listOfNotNull(error).flatMap { listOf("") + wrap(it).map(::bad) }
            val help = if (many) keys("↑ ↓" to "move", "Space" to "select", "Enter" to "next", "Esc" to "back") else keys("↑ ↓" to "choose", "Enter" to "next", "Esc" to "back", "Ctrl+C" to "quit")
            screen.draw(frame(question.page, step, summary, body, help))
            when (val key = next()) {
                Key.Special.UP -> selected = (selected + choices.size - 1) % choices.size
                Key.Special.DOWN -> selected = (selected + 1) % choices.size
                Key.Special.ESCAPE -> return Answer(value(), isGiven = false)
                Key.Special.ENTER -> read(question, value()).onSuccess { return Answer(it, isGiven = true) }.onFailure { error = it.message }
                is Key.Typed -> when {
                    key.char == ' ' && many -> choices[selected].value.let { if (!checked.remove(it)) checked += it }.also { error = null }
                    key.char - '1' in choices.indices -> selected = key.char - '1'
                }
                else -> {}
            }
        }
    }

    private fun choiceLines(choices: List<Choice>, selected: Int, checked: Set<String>?): List<String> {
        val column = choices.maxOf { it.label.length }
        return choices.flatMapIndexed { index, choice ->
            val box = when {
                checked == null -> ""
                choice.value in checked -> "[x] "
                else -> "[ ] "
            }
            val label = box + choice.label.padEnd(column)
            val detail = wrap(choice.detail, textWidth - label.length - 5)
            listOf("${if (index == selected) accent("► $label") else "  $label"}   ${dim(detail.first())}") +
                detail.drop(1).map { " ".repeat(label.length + 5) + dim(it) }
        }
    }

    private fun typed(question: Question, step: String, summary: List<Pair<String, String>>, start: String): Answer {
        var text = read(question, start).getOrDefault(start)
        var error: String? = null
        while (true) {
            val value = read(question, text).getOrNull()
            val room = textWidth - 4
            val note = error?.let { wrap(it).map(::bad) } ?: listOf(if (value != null && value != text && value.isNotEmpty()) "${dim("Becomes:")} $value" else "")
            val line = "${accent("►")} ${shorten(text, room)}${if (screen.colors) "$ESC[7m $ESC[0m" else "_"}"
            screen.draw(frame(question.page, step, summary, listOf(line, "") + note, keys("Enter" to "next", "Delete" to "clear", "Esc" to "back", "Ctrl+C" to "quit")))
            val key = next()
            when (key) {
                Key.Special.ENTER -> read(question, text).onSuccess { return Answer(it, isGiven = true) }.onFailure { error = it.message }
                Key.Special.ESCAPE -> return Answer(text, isGiven = false)
                Key.Special.DELETE -> text = ""
                Key.Special.BACKSPACE -> text = text.dropLast(1)
                is Key.Typed -> text += key.char
                else -> {}
            }
            if (key != Key.Special.ENTER && key != null) error = null
        }
    }

    private fun read(question: Question, text: String): Result<String> = try {
        Result.success(question.read(text.trim()))
    } catch (e: SetupError) {
        Result.failure(SetupError(e.message.orEmpty().replaceFirstChar { it.uppercase() }))
    }

    private fun next(): Key? = screen.read().also { if (it == Key.Special.CANCEL) throw Cancelled() }

    // --- drawing

    private val textWidth get() = (screen.width - 4).coerceIn(30, 92)

    /** Earlier answers are shown as far as there is room, the latest ones first; in a very small window the help goes as well. */
    private fun frame(page: MenuPage, step: String, summary: List<Pair<String, String>>, body: List<String>, keys: String): List<String> {
        val top = listOf("", bold(TITLE) + dim(step.padStart(textWidth - TITLE.length)), dim("─".repeat(textWidth)))
        val title = listOf("") + wrap(page.title).map(::accent)
        val end = listOf("") + body + listOf("", keys)
        var room = screen.height - 1 - top.size - title.size - end.size
        val help = wrap(page.help).map(::dim).takeIf { it.size <= room }.orEmpty()
        room -= help.size
        val answers = summary.takeLast(room.coerceAtLeast(0)).map { (label, value) -> "${good("√")} ${dim(label.padEnd(20))} ${shorten(value, textWidth - 23)}" }
        return (top + answers + title + help + end).map { if (it.isEmpty()) it else "  $it" }
    }

    private fun keys(vararg pairs: Pair<String, String>) = pairs.joinToString("   ") { (key, meaning) -> "${accent(key)} $meaning" }

    private fun wrap(text: String, width: Int = textWidth): List<String> {
        val lines = mutableListOf("")
        text.split(' ').forEach { word ->
            val line = lines.last()
            if (line.isNotEmpty() && line.length + 1 + word.length > width.coerceAtLeast(10)) lines += word
            else lines[lines.lastIndex] = if (line.isEmpty()) word else "$line $word"
        }
        return lines
    }

    private fun shorten(text: String, width: Int) = if (text.length <= width) text else "…" + text.takeLast(width - 1)

    private fun bold(text: String) = styled("1", text)
    private fun dim(text: String) = styled("90", text)
    private fun accent(text: String) = styled("1;38;5;99", text)
    private fun good(text: String) = styled("32", text)
    private fun bad(text: String) = styled("31", text)
    private fun styled(code: String, text: String) = if (screen.colors && text.isNotEmpty()) "$ESC[${code}m$text$ESC[0m" else text

    private companion object {
        const val ESC = "\u001B"
        const val TITLE = "New app"

        /** It shows 24-bit colors wrong. */
        val IS_APPLE_TERMINAL = System.getenv("TERM_PROGRAM") == "Apple_Terminal"
    }
}
