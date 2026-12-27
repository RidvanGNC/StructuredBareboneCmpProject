package org.structured_barebone.cmp_project

import org.structured_barebone.shared.model.AppLanguage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * User-visible text lives in localized resources only. These tests scan the sources and resource files of
 * every module; see the localization section of `docs/architecture-decisions.md`.
 */
class LocalizationRulesTest {
    private val root = File("..").canonicalFile

    private val allFiles: List<File> = root.walkTopDown()
        .onEnter { it.name !in IGNORED_DIRECTORIES }
        .filter { it.isFile }
        .toList()

    private fun File.code(): String = readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(?m)//.*$"""), "")

    private fun relative(file: File) = file.relativeTo(root).invariantSeparatorsPath

    @Test
    fun ui_sources_have_no_hard_coded_user_visible_text() {
        val uiSources = allFiles
            .filter { it.extension == "kt" && Regex("""/src/[a-zA-Z]*Main/""").containsMatchIn(it.invariantSeparatorsPath) }
            .filter { it.readText().contains("@Composable") }
        assertTrue(uiSources.isNotEmpty(), "No composable sources found; the scan is broken")

        val violations = uiSources.flatMap { file ->
            val code = file.code()
            LITERAL_TEXT_PATTERNS.flatMap { pattern -> pattern.findAll(code).map { "${relative(file)}: ${it.value.trim()}" } }
        }
        assertTrue(
            violations.isEmpty(),
            "Hard-coded UI text found; move it to composeResources/values*/strings.xml and use stringResource:\n" +
                violations.joinToString("\n"),
        )
    }

    @Test
    fun every_language_has_a_resource_file_next_to_the_default_one() {
        val defaults = stringFiles().filter { it.parentFile.name == "values" }
        assertTrue(defaults.isNotEmpty(), "No string resources found; the scan is broken")

        val missing = defaults.flatMap { default ->
            AppLanguage.entries.mapNotNull { it.tag }.filter { it != DEFAULT_LANGUAGE }
                .filter { !File(default.parentFile.parentFile, "values-$it/strings.xml").isFile }
                .map { "${relative(default)} has no values-$it" }
        }
        assertTrue(missing.isEmpty(), "Missing translations:\n" + missing.joinToString("\n"))
    }

    // setup:if android
    @Test
    fun android_offers_every_language_in_the_system_settings() {
        val offered = Regex("""<locale android:name="([^"]+)"""")
            .findAll(File(root, "androidApp/src/main/res/xml/locales_config.xml").readText()).map { it.groupValues[1] }.toList()

        assertEquals(AppLanguage.entries.mapNotNull { it.tag }, offered)
        assertTrue("@xml/locales_config" in File(root, "androidApp/src/main/AndroidManifest.xml").readText())
    }
    // setup:end

    @Test
    fun translations_have_the_same_keys_and_placeholders_as_the_default() {
        val defaults = stringFiles().filter { it.parentFile.name == "values" }
        val problems = defaults.flatMap { default ->
            val reference = parse(default)
            default.parentFile.parentFile.listFiles().orEmpty()
                .filter { it.isDirectory && it.name.startsWith("values-") }
                .map { File(it, "strings.xml") }
                .filter { it.isFile }
                .flatMap { translation ->
                    val entries = parse(translation)
                    val missing = reference.keys - entries.keys
                    val extra = entries.keys - reference.keys
                    val differing = reference.keys.intersect(entries.keys)
                        .filter { placeholders(reference.getValue(it)) != placeholders(entries.getValue(it)) }
                    buildList {
                        if (missing.isNotEmpty()) add("${relative(translation)} lacks keys: $missing")
                        if (extra.isNotEmpty()) add("${relative(translation)} has unknown keys: $extra")
                        if (differing.isNotEmpty()) add("${relative(translation)} changes placeholders of: $differing")
                    }
                }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun plurals_have_every_form_their_language_needs() {
        val defaults = stringFiles().filter { it.parentFile.name == "values" }
        assertTrue(defaults.any { plurals(it.readText()).isNotEmpty() }, "No plurals found; the scan is broken")

        val problems = defaults.flatMap { default ->
            languagesOf(default).flatMap { (language, file) ->
                pluralProblems(language, default.readText(), file.readText()).map { "${relative(file)}: $it" }
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun a_missing_plural_form_is_noticed() {
        val reference = resource("days", "one" to $$"%1$d day", "other" to $$"%1$d days")
        val complete = resource("days", "one" to $$"%1$d gün", "other" to $$"%1$d gün")

        assertEquals(emptyList(), pluralProblems("tr", reference, complete))
        assertEquals(
            listOf("days needs the forms [one, other] but has [other]"),
            pluralProblems("tr", reference, resource("days", "other" to $$"%1$d gün")),
        )
        assertEquals(listOf("lacks plurals: [days]"), pluralProblems("tr", reference, "<resources></resources>"))
        assertEquals(listOf("unknown plurals: [days]"), pluralProblems("tr", "<resources></resources>", complete))
        assertEquals(
            listOf("days has other placeholders than the default"),
            pluralProblems("tr", reference, resource("days", "one" to $$"%1$d gün", "other" to "gün")),
        )
        assertEquals(
            listOf("the plural forms of \"xx\" are not listed in PLURAL_FORMS"),
            pluralProblems("xx", reference, reference),
        )
    }

    /** Koin silently replaces a definition of the same type and name, so an unnamed table would hide another one. */
    @Test
    fun every_message_text_table_of_a_feature_has_a_name() {
        val unnamed = allFiles
            .filter { it.extension == "kt" && Regex("""/src/[a-zA-Z]*Main/""").containsMatchIn(it.invariantSeparatorsPath) }
            .filter { UNNAMED_TEXT_TABLE.containsMatchIn(it.code()) }
            .map { relative(it) }
        assertTrue(unnamed.isEmpty(), "Register MessageTexts with its own named(...) qualifier: $unnamed")
    }

    @Test
    fun an_unnamed_message_text_table_is_noticed() {
        listOf("single { MessageTexts(texts) }", "single<MessageTexts> { notesTexts }", "factory { MessageTexts(texts) }")
            .forEach { assertTrue(UNNAMED_TEXT_TABLE.containsMatchIn(it), it) }
        listOf("""single(named("notes")) { MessageTexts(texts) }""", """single<MessageTexts>(named("notes")) { notesTexts }""", "single { AppMessages() }")
            .forEach { assertFalse(UNNAMED_TEXT_TABLE.containsMatchIn(it), it) }
    }

    /** The resource files next to [default] by language, itself included. */
    private fun languagesOf(default: File): List<Pair<String, File>> =
        listOf(DEFAULT_LANGUAGE to default) + default.parentFile.parentFile.listFiles().orEmpty()
            .filter { it.isDirectory && it.name.startsWith("values-") }
            .map { it.name.removePrefix("values-") to File(it, "strings.xml") }
            .filter { (_, file) -> file.isFile }

    private fun pluralProblems(language: String, reference: String, translation: String): List<String> {
        val needed = PLURAL_FORMS[language] ?: return listOf("the plural forms of \"$language\" are not listed in PLURAL_FORMS")
        val expected = plurals(reference)
        val actual = plurals(translation)
        return buildList {
            (expected.keys - actual.keys).let { if (it.isNotEmpty()) add("lacks plurals: $it") }
            (actual.keys - expected.keys).let { if (it.isNotEmpty()) add("unknown plurals: $it") }
            expected.keys.intersect(actual.keys).forEach { name ->
                val forms = actual.getValue(name)
                if (forms.keys != needed) add("$name needs the forms $needed but has ${forms.keys}")
                val placeholders = expected.getValue(name)["other"]?.let(::placeholders)
                if (forms["other"]?.let(::placeholders) != placeholders) add("$name has other placeholders than the default")
            }
        }
    }

    /** Plural name to its texts by quantity. */
    private fun plurals(resources: String): Map<String, Map<String, String>> =
        Regex("""<plurals name="([^"]+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(resources).associate { plural ->
            plural.groupValues[1] to Regex("""<item quantity="([^"]+)">(.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(plural.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
        }

    private fun resource(name: String, vararg forms: Pair<String, String>) = forms.joinToString(
        separator = "",
        prefix = "<resources><plurals name=\"$name\">",
        postfix = "</plurals></resources>",
    ) { (quantity, text) -> "<item quantity=\"$quantity\">$text</item>" }

    private fun stringFiles(): List<File> = allFiles.filter {
        it.name == "strings.xml" && it.invariantSeparatorsPath.contains("/composeResources/")
    }

    private fun parse(file: File): Map<String, String> =
        Regex("""<string name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }

    private fun placeholders(text: String): List<String> =
        Regex("""%\d+\$[sd]""").findAll(text).map { it.value }.sorted().toList()

    private companion object {
        const val DEFAULT_LANGUAGE = "en"
        val IGNORED_DIRECTORIES = setOf("build", ".gradle", ".git", ".kotlin")
        val UNNAMED_TEXT_TABLE = Regex("""\b(?:single|factory)\s*(?:<\s*MessageTexts\s*>\s*\{|\{\s*MessageTexts\()""")

        /** The plural categories each language uses for whole numbers and decimals (CLDR "Language Plural Rules"). */
        val PLURAL_FORMS = mapOf("en" to setOf("one", "other"), "tr" to setOf("one", "other"))

        /** Text passed to composables or accessibility properties as a string literal. */
        val LITERAL_TEXT_PATTERNS = listOf(
            Regex("""\bText\(\s*"[^"]*""""),
            Regex("""\b(?:text|label|title|placeholder|contentDescription|supportingText)\s*=\s*"[^"]*""""),
        )
    }
}
