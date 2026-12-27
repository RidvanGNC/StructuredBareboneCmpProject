package org.structured_barebone.tools.setup

/**
 * A module under `packages/`. It offers one public value or function `<name>Feature`, which the app lists.
 *
 * @property excludes the modules it cannot share an app with, as its `FeatureModule` says.
 */
class Module(val name: String, val packageName: String, val feature: String, private val isFunction: Boolean, val excludes: Set<String>) {
    val expression get() = if (isFunction) "$feature()" else feature
    val import get() = "import $packageName.$feature"
}

/**
 * The optional modules of a project and the three places that know them: `settings.gradle.kts` (the module exists),
 * `composeApp/build.gradle.kts` (the app may use it) and `InstalledFeatures.kt` (the app shows it). A place that does not
 * look as expected stops the command with the line to write by hand.
 */
class Modules(private val files: ProjectFiles) {
    private val featuresFile = files.paths.singleOrNull { it.startsWith("composeApp/src/commonMain/") && it.endsWith("/InstalledFeatures.kt") }
        ?: throw SetupError("composeApp/src/commonMain/.../InstalledFeatures.kt not found; is this a project of this template?")

    /** The package all others lie in, for example `com.example.notes`. */
    val basePackage: String = Regex("""(?m)^import (\S+)\.navigation\.AppFeatures$""").find(files.text(featuresFile))?.groupValues?.get(1)
        ?: throw SetupError("$featuresFile: no import of navigation.AppFeatures, so the base package is unknown")

    fun names(): List<String> = files.paths
        .mapNotNull { Regex("""^packages/([^/]+)/build\.gradle\.kts$""").find(it)?.groupValues?.get(1) }

    fun find(name: String): Module {
        if (name !in names()) throw SetupError("There is no packages/$name. Modules here: ${names().joinToString().ifEmpty { "none" }}")
        val feature = camelCase(name) + "Feature"
        val declaration = Regex("""(?m)^(val|fun) $feature\b""")
        val (path, text) = files.texts().filter { (path) -> path.startsWith("packages/$name/src/commonMain/kotlin/") }
            .singleOrNull { (_, text) -> declaration.containsMatchIn(text) }
            ?: throw SetupError("packages/$name/src/commonMain has no public `$feature`, the value the app installs")
        val packageName = Regex("""(?m)^package (\S+)""").find(text)?.groupValues?.get(1) ?: throw SetupError("$path has no package")
        val excludes = Regex("""\bexcludes\s*=\s*setOf\(([^)]*)\)""").find(text)?.groupValues?.get(1).orEmpty()
        return Module(
            name, packageName, feature,
            isFunction = declaration.find(text)!!.groupValues[1] == "fun",
            excludes = Regex("\"([^\"]+)\"").findAll(excludes).map { it.groupValues[1] }.toSet(),
        )
    }

    /** Every module that can be in one app with the others. One that excludes another is an alternative to it and not among them. */
    fun combinable(): List<String> = names().let { all -> all.filter { name -> find(name).excludes.none { it in all } } }

    /** Refuses [together] when one of them excludes another one. */
    fun checkCombination(together: List<String>, advice: String = "") {
        for (name in together) find(name).excludes.firstOrNull { it in together }?.let {
            throw SetupError("packages/$name and packages/$it cannot be in one app$advice")
        }
    }

    fun isInstalled(name: String): Boolean = dependencyLine(name).let { line -> appDependencies().any { line.matches(it) } } &&
        featureList().entries.any { it.names(camelCase(name) + "Feature") }

    /** Installs the module; places that have it already stay as they are. */
    fun add(name: String) {
        val module = find(name)
        names().filter { it != name && isInstalled(it) }
            .forEach { checkCombination(listOf(name, it), advice = ". Take the other one out first: module remove $it") }
        include(name)
        addDependency(name)
        addFeature(module)
    }

    /** Takes the module out of the app. Its folder stays in the build, so it is still compiled and tested. */
    fun remove(name: String) {
        val module = find(name)
        val users = appSources(module).filterNot { it == featuresFile || "Test/" in it }
        if (users.isNotEmpty()) throw SetupError("These files of the app use packages/$name, change them first: ${users.joinToString()}")
        val line = dependencyLine(name)
        val block = appDependencyBlock(BUILD, files.text(BUILD).split("\n"))
        editLines(BUILD) { lines -> lines.filterIndexed { index, text -> index !in block || !line.matches(text) } }
        removeFeature(module)
    }

    /**
     * Removes the module, its folder, its regions (see [Regions]) in other files, and the tests of the app that are about
     * it. Returns the files that still mention it, for the user to look at.
     */
    fun delete(name: String): List<String> {
        val dependents = files.texts().filter { (path, text) ->
            path.endsWith("/build.gradle.kts") && path != BUILD && !path.startsWith("packages/$name/") &&
                text.lines().any { dependencyLine(name).matches(it) }
        }.map { it.first.substringBeforeLast('/') }
        if (dependents.isNotEmpty()) throw SetupError("packages/$name is needed by ${dependents.joinToString()}")
        val tests = appSources(find(name)).filter { "Test/" in it }

        remove(name)
        files.texts().filter { (_, text) -> name in Regions.conditions(text) }.forEach { (path, text) ->
            files.write(path, Regions.resolve(path, text) { if (it == name) Regions.Decision.DROP else Regions.Decision.LEAVE })
        }
        tests.forEach(files::delete)
        editLines(BUILD) { lines -> lines.filterNot { dependencyLine(name).matches(it) } }
        editLines(SETTINGS) { lines -> lines.filterNot { includeLine(name).matches(it) } }
        files.delete("packages/$name")
        return files.texts().filter { (_, text) -> Regex("""packages[:/]$name\b""").containsMatchIn(text) }.map { it.first }
    }

    private fun appSources(module: Module): List<String> = files.texts()
        .filter { (path, text) -> path.startsWith("composeApp/src/") && Regex("""\b${Regex.escape(module.packageName)}\.""").containsMatchIn(text) }
        .map { it.first }

    // settings.gradle.kts

    private fun includeLine(name: String) = Regex("""^include\(":packages:${Regex.escape(name)}"\)\s*(//.*)?$""")

    /** Modules in the order of the settings; new entries in the other places keep to it. */
    private fun included(): List<String> =
        Regex("""(?m)^include\(":packages:([^"]+)"\)""").findAll(files.text(SETTINGS)).map { it.groupValues[1] }.toList()

    private fun include(name: String) {
        if (name in included()) return
        editLines(SETTINGS) { lines ->
            val last = lines.indexOfLast { it.startsWith("include(\":packages:") }.takeIf { it >= 0 }
                ?: lines.indexOfLast { it.startsWith("include(\"") }.takeIf { it >= 0 }
                ?: throw byHand(SETTINGS, lines.size, "no include(\"...\") line", "include(\":packages:$name\")")
            lines.insert(last + 1, "include(\":packages:$name\")")
        }
    }

    // composeApp/build.gradle.kts

    private fun dependencyLine(name: String) =
        Regex("""^\s*(?:implementation|api)\(project\((?:path\s*=\s*)?":packages:${Regex.escape(name)}"\)\).*$""")

    /** The lines between `commonMain.dependencies {` and its closing brace. */
    private fun appDependencyBlock(path: String, lines: List<String>): IntRange {
        val start = lines.indexOfFirst { it.trim() == "commonMain.dependencies {" }
        if (start < 0) throw byHand(path, 1, "no `commonMain.dependencies {`", "the dependency on the module in the dependencies of commonMain")
        var depth = 0
        val end = (start..lines.lastIndex).firstOrNull { index ->
            depth += lines[index].count { it == '{' } - lines[index].count { it == '}' }
            depth == 0
        } ?: throw byHand(path, start + 1, "`commonMain.dependencies {` is not closed", "its closing brace")
        return start + 1 until end
    }

    private fun appDependencies(): List<String> = files.text(BUILD).split("\n").let { it.slice(appDependencyBlock(BUILD, it)) }

    private fun addDependency(name: String) {
        if (appDependencies().any { dependencyLine(name).matches(it) }) return
        editLines(BUILD) { lines ->
            val block = appDependencyBlock(BUILD, lines)
            val later = included().dropWhile { it != name }.drop(1)
            val next = block.firstOrNull { index -> later.any { dependencyLine(it).matches(lines[index]) } }
            val last = block.lastOrNull { ":packages:" in lines[it] }
                ?: block.lastOrNull { "InstalledFeatures.kt" in lines[it] } // the comment above the entries
                ?: block.lastOrNull { Regex("""^\s*(implementation|api)\(project\(""").containsMatchIn(lines[it]) }
            val entry = "implementation(project(\":packages:$name\"))"
            val at = next ?: last?.plus(1) ?: throw byHand(BUILD, block.first, "no dependency on a project in commonMain", entry)
            lines.insert(at, lines[last ?: at].takeWhile { it == ' ' } + entry)
        }
    }

    // InstalledFeatures.kt

    /** The `features = ...` argument: [start] to [end] is the expression, [entries] are its elements without the commas. */
    private class FeatureList(val start: Int, val end: Int, val entries: List<Entry>, val multiline: Boolean) {
        class Entry(val range: IntRange, val text: String) {
            fun names(feature: String) = Regex("""\b$feature\b""").containsMatchIn(text)
        }
    }

    private fun featureList(): FeatureList {
        val text = files.text(featuresFile)
        val start = Regex("""(?m)^\s*features\s*=\s*(?=(?:emptyList\(\)|listOf\())""").find(text)?.range?.last?.plus(1)
            ?: throw byHand(featuresFile, line(text, text.indexOf("AppFeatures(")), "expected `features = emptyList()` or `features = listOf(...)`", "the feature of the module in that list")
        if (text.startsWith("emptyList()", start)) return FeatureList(start, start + "emptyList()".length, emptyList(), false)

        val open = start + "listOf(".length
        val entries = mutableListOf<FeatureList.Entry>()
        var depth = 0
        var from = open
        var index = open
        fun close() {
            val raw = text.substring(from, index)
            // A comment above an entry belongs to it.
            if (raw.lines().any { it.isNotBlank() && !it.trim().startsWith("//") }) {
                val first = from + raw.indexOfFirst { !it.isWhitespace() }
                entries += FeatureList.Entry(first until first + raw.trim().length, raw.trim())
            }
            from = index + 1
        }
        while (index < text.length) {
            when (text[index]) {
                '"' -> index = text.indexOf('"', index + 1).takeIf { it > 0 } ?: text.length
                '/' -> if (text.startsWith("//", index)) index = text.indexOf('\n', index) - 1
                '(', '[', '{' -> depth++
                ',' -> if (depth == 0) close()
                ')', ']', '}' -> {
                    if (depth == 0) {
                        close()
                        return FeatureList(start, index + 1, entries, '\n' in text.substring(open, index))
                    }
                    depth--
                }
            }
            index++
        }
        throw byHand(featuresFile, line(text, start), "`features = listOf(` is not closed", "its closing parenthesis")
    }

    private fun addFeature(module: Module) {
        val list = featureList()
        if (list.entries.any { it.names(module.feature) }) return
        val later = included().dropWhile { it != module.name }.drop(1).map { camelCase(it) + "Feature" }
        val before = list.entries.firstOrNull { entry -> later.any(entry::names) }
        val text = files.text(featuresFile)
        val changed = if (list.entries.isEmpty()) {
            val indent = text.substring(text.lastIndexOf('\n', list.start) + 1).takeWhile { it == ' ' }
            text.replaceRange(list.start, list.end, "listOf(\n$indent    ${module.expression},\n$indent)")
        } else if (list.multiline) {
            val indent = " ".repeat(list.entries.first().range.first - text.lastIndexOf('\n', list.entries.first().range.first) - 1)
            if (before != null) {
                text.replaceRange(before.range.first, before.range.first, "${module.expression},\n$indent")
            } else {
                val end = list.entries.last().range.last + 1
                val comma = if (text.startsWith(",", end)) 1 else 0
                text.replaceRange(end, end + comma, ",\n$indent${module.expression},")
            }
        } else {
            val entries = list.entries.map { it.text }.toMutableList()
            entries.add(if (before == null) entries.size else list.entries.indexOf(before), module.expression)
            text.replaceRange(list.start, list.end, "listOf(${entries.joinToString()})")
        }
        files.write(featuresFile, addImport(changed, module.import))
    }

    private fun removeFeature(module: Module) {
        val list = featureList()
        val text = files.text(featuresFile)
        val rest = list.entries.filterNot { it.names(module.feature) }
        val changed = when {
            rest.size == list.entries.size -> text
            rest.isEmpty() -> text.replaceRange(list.start, list.end, "emptyList()")
            list.multiline -> list.entries.filter { it !in rest }.asReversed().fold(text) { result, entry ->
                val end = entry.range.last + 1
                val next = if (result.startsWith(",", end)) end + 1 else end
                result.removeRange(result.lastIndexOf('\n', entry.range.first), next)
            }
            else -> text.replaceRange(list.start, list.end, "listOf(${rest.joinToString { it.text }})")
        }
        files.write(featuresFile, changed.split("\n").filterNot { it.startsWith("import ${module.packageName}.") }.joinToString("\n"))
    }

    private fun addImport(text: String, import: String): String {
        val lines = text.split("\n")
        if (import in lines) return text
        val next = lines.indexOfFirst { it.startsWith("import ") && it > import }.takeIf { it >= 0 }
            ?: (lines.indexOfLast { it.startsWith("import ") } + 1)
        return lines.insert(next, import).joinToString("\n")
    }

    private fun editLines(path: String, edit: (List<String>) -> List<String>) =
        files.write(path, edit(files.text(path).split("\n")).joinToString("\n"))

    private fun List<String>.insert(index: Int, line: String) = take(index) + line + drop(index)

    private fun line(text: String, offset: Int) = text.take(offset.coerceAtLeast(0)).count { it == '\n' } + 1

    private fun byHand(path: String, line: Int, problem: String, entry: String) =
        SetupError("$path:$line: $problem. Nothing was changed; write by hand: $entry")

    companion object {
        private const val SETTINGS = "settings.gradle.kts"
        private const val BUILD = "composeApp/build.gradle.kts"

        /** `field-notes` becomes `fieldNotes`. */
        fun camelCase(name: String): String = pascalCase(name).replaceFirstChar { it.lowercase() }

        /** `field-notes` becomes `FieldNotes`. */
        fun pascalCase(name: String): String = name.split('-', '_').joinToString("") { word -> word.replaceFirstChar { it.uppercase() } }
    }
}
