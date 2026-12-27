package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.FeatureTemplate
import org.structured_barebone.tools.setup.SetupError

/**
 * One thing a product needs to know. The answer comes from the option [key], from the user, or is the [default].
 *
 * @property read turns text into the value to keep, or throws a [SetupError] that says what is wrong with it.
 */
class Question(val key: String, val text: String, val default: String, val read: (String) -> String)

/**
 * Asks for whatever [options] do not say.
 *
 * @param readLine the next line the user types, null at the end of the input; pass null to ask nothing.
 */
class Questions(private val options: Map<String, String>, private val readLine: (() -> String?)?, private val out: (String) -> Unit) {
    fun answer(question: Question): String {
        options[question.key]?.let { value ->
            return try {
                question.read(value.trim())
            } catch (e: SetupError) {
                throw SetupError("--${question.key}: ${e.message}")
            }
        }
        if (readLine == null) return question.read(question.default)
        while (true) {
            out("${question.text}${question.default.ifEmpty { null }?.let { " [$it]" }.orEmpty()}: ")
            val line = readLine.invoke() ?: throw SetupError("No answer. Give the answers as options, or accept the defaults with --yes.")
            try {
                return question.read(line.trim().ifEmpty { question.default })
            } catch (e: SetupError) {
                out("  ${e.message}")
            }
        }
    }

    companion object {
        fun readName(text: String): String = when {
            text.length !in 1..40 -> throw SetupError("a name has 1 to 40 characters")
            !text.all { it.isLetterOrDigit() || it in " .-_+" } -> throw SetupError("a name has letters, digits, spaces and . - _ + only")
            text.none { it.isLetterOrDigit() } -> throw SetupError("a name needs a letter or a digit")
            TemplateNames.isIn(text) -> throw SetupError("that is the name of the template")
            else -> text
        }

        fun readId(text: String): String {
            val parts = text.split('.')
            return when {
                text.length > 80 || parts.size < 2 || !parts.all { Regex("[a-z][a-z0-9_]*").matches(it) } ->
                    throw SetupError("an id looks like com.example.notes: two or more parts of small letters, digits and _, each starting with a letter, 80 characters at most")
                parts.any { it in FeatureTemplate.UNUSABLE } -> throw SetupError("'${parts.first { it in FeatureTemplate.UNUSABLE }}' cannot be part of a package name")
                TemplateNames.isIn(text) -> throw SetupError("that is the id of the template")
                else -> text
            }
        }

        /** Android refuses plain http in a release, so only an address on the developer's computer may have it. */
        fun readBackend(text: String): String {
            if (text.isEmpty() || text == "none") return ""
            val address = Regex("""(https?)://([A-Za-z0-9.-]+)(:\d{1,5})?(/[A-Za-z0-9._~/-]*)?""").matchEntire(text)
                ?: throw SetupError("an address looks like https://api.example.com, without a user, query or fragment")
            val (scheme, host) = address.destructured
            if (scheme == "http" && host !in setOf("localhost", "127.0.0.1", "10.0.2.2")) {
                throw SetupError("only https; http works for localhost, 127.0.0.1 and 10.0.2.2")
            }
            return text.trimEnd('/')
        }

        fun readOne(allowed: List<String>): (String) -> String = { text ->
            if (text in allowed) text else throw SetupError("one of ${allowed.joinToString()}")
        }

        /** Several of [allowed] separated by commas; `all` and `none` are short for every one of [all] and no one. */
        fun readSome(allowed: List<String>, all: List<String> = allowed): (String) -> String = { text ->
            val chosen = when (text) {
                "all" -> all
                "none", "" -> emptyList()
                else -> text.split(',').map { it.trim() }
            }
            (chosen - allowed.toSet()).firstOrNull()?.let {
                throw SetupError("'$it' is not one of ${allowed.joinToString().ifEmpty { "them; there are none" }}")
            }
            allowed.filter { it in chosen }.joinToString(",")
        }

        fun readYesNo(text: String): String = when (text.lowercase()) {
            "y", "yes" -> "yes"
            "n", "no" -> "no"
            else -> throw SetupError("yes or no")
        }
    }
}
