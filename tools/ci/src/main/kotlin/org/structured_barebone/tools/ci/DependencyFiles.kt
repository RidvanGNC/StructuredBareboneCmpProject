package org.structured_barebone.tools.ci

const val CATALOG = "gradle/libs.versions.toml"
const val WRAPPER = "gradle/wrapper/gradle-wrapper.properties"
const val WORKFLOWS = ".github/workflows"

/** A Maven module behind a catalog version; [plugin] marks a Gradle plugin marker artifact. */
data class CatalogModule(val group: String, val name: String, val plugin: Boolean) {
    val coordinate get() = "$group:$name"
}

/** One `[versions]` key and everything that uses it: the modules move together or not at all. */
data class CatalogVersion(val key: String, val version: String, val modules: List<CatalogModule>)

data class ActionReference(val repository: String, val sha: String)

/** Reads and edits version text only; layout, comments and line endings of the files stay as they are. */
object DependencyFiles {
    private const val KOTLIN = "org.jetbrains.kotlin"
    private val section = Regex("^\\s*\\[([A-Za-z]+)]")
    private val versionLine = Regex("^\\s*([A-Za-z0-9_.-]+)\\s*=\\s*\"([^\"]+)\"")
    private val versionRef = Regex("version\\.ref\\s*=\\s*\"([^\"]+)\"")
    private val module = Regex("module\\s*=\\s*\"([^:\"]+):([^\"]+)\"")
    private val group = Regex("group\\s*=\\s*\"([^\"]+)\"")
    private val name = Regex("name\\s*=\\s*\"([^\"]+)\"")
    private val pluginId = Regex("(?:^|[{,\\s])id\\s*=\\s*\"([^\"]+)\"")
    private val distribution = Regex("(/gradle-)([0-9][0-9.]*)(-(?:bin|all)\\.zip)")
    private val pomDependency = Regex("(?s)<dependency>.*?</dependency>")
    private val pomManagement = Regex("(?s)<dependencyManagement>.*?</dependencyManagement>")
    private val uses = Regex("uses:\\s*([\\w.-]+/[\\w.-]+)((?:/[\\w.-]+)*)@([0-9a-f]{40})\\b")

    /** Catalog versions with their modules, and the entries that carry an inline version (not evaluated). */
    fun readCatalog(text: String): Pair<List<CatalogVersion>, List<String>> {
        val versions = linkedMapOf<String, String>()
        val users = mutableMapOf<String, MutableList<CatalogModule>>()
        val inline = mutableListOf<String>()
        var current = ""
        for (line in text.lineSequence()) {
            section.find(line)?.let { current = it.groupValues[1] }
            val code = line.trim()
            if (code.isEmpty() || code.startsWith("#") || code.startsWith("[")) continue
            when (current) {
                "versions" -> versionLine.find(line)?.let { versions[it.groupValues[1]] = it.groupValues[2] }
                "libraries", "plugins" -> {
                    val entry = if (current == "plugins") {
                        pluginId.find(code)?.groupValues?.get(1)?.let { CatalogModule(it, "$it.gradle.plugin", plugin = true) }
                    } else {
                        module.find(code)?.let { CatalogModule(it.groupValues[1], it.groupValues[2], plugin = false) }
                            ?: group.find(code)?.let { g -> name.find(code)?.let { CatalogModule(g.groupValues[1], it.groupValues[1], plugin = false) } }
                    }
                    val ref = versionRef.find(code)?.groupValues?.get(1)
                    if (entry == null || ref == null) inline += code.substringBefore('=').trim()
                    else users.getOrPut(ref) { mutableListOf() } += entry
                }
            }
        }
        return versions.map { (key, version) -> CatalogVersion(key, version, users[key].orEmpty()) } to inline
    }

    /**
     * The versions of the other catalog entries a release of [entry] was built with, by key.
     * All of Kotlin has one version, so any of its artifacts counts: libraries name `kotlin-stdlib`, the catalog does not.
     *
     * @param pom the published POM file of one of its modules in that release.
     */
    fun neededVersions(entry: CatalogVersion, catalog: Collection<CatalogVersion>, pom: (CatalogModule) -> String?): Map<String, Version> {
        fun unit(coordinate: String) = if (coordinate.startsWith("$KOTLIN:")) KOTLIN else coordinate
        val keys = catalog.filter { it.key != entry.key }
            .flatMap { other -> other.modules.filterNot { it.plugin }.map { unit(it.coordinate) to other.key } }.toMap()
        return entry.modules.filterNot { it.plugin }.mapNotNull(pom).flatMap(::readPomDependencies)
            .mapNotNull { (coordinate, version) -> keys[unit(coordinate)]?.let { it to version } }
            .groupBy({ it.first }, { it.second }).mapValues { (_, versions) -> versions.max() }
    }

    /** Coordinate and version of what a module brings along: no test dependencies, no entries without a version of their own. */
    private fun readPomDependencies(pom: String): List<Pair<String, Version>> =
        pomDependency.findAll(pom.replace(pomManagement, "")).mapNotNull { match ->
            fun tag(name: String) = Regex("<$name>\\s*([^<]+?)\\s*</$name>").find(match.value)?.groupValues?.get(1)
            val version = tag("version")?.let(Version::parse)
            if (version == null || tag("scope") == "test") null else "${tag("groupId")}:${tag("artifactId")}" to version
        }.toList()

    fun setCatalogVersion(text: String, key: String, from: String, to: String): String =
        replaceOnce(text, Regex("(?m)^(\\s*${Regex.escape(key)}\\s*=\\s*\")${Regex.escape(from)}(\")"), to, "$key in the version catalog")

    fun readWrapperVersion(text: String): String? = distribution.find(text)?.groupValues?.get(2)

    fun setWrapperVersion(text: String, from: String, to: String): String =
        replaceOnce(text, Regex("(/gradle-)${Regex.escape(from)}(-(?:bin|all)\\.zip)"), to, "the Gradle distribution URL")

    /** Actions pinned by commit SHA; local (`./`) and unpinned references are not matched. */
    fun readActions(text: String): Set<ActionReference> =
        uses.findAll(text).map { ActionReference(it.groupValues[1], it.groupValues[3]) }.toSet()

    /** Moves every use of [action] to [sha] and writes the full version as the trailing comment. */
    fun setAction(text: String, action: ActionReference, sha: String, tag: String): String =
        Regex("(uses:\\s*${Regex.escape(action.repository)}(?:/[\\w.-]+)*@)${action.sha}\\b[ \\t]*(?:#[^\\r\\n]*)?")
            .replace(text) { "${it.groupValues[1]}$sha # $tag" }

    private fun replaceOnce(text: String, pattern: Regex, to: String, what: String): String {
        val count = pattern.findAll(text).count()
        check(count == 1) { "expected one match for $what, found $count" }
        return pattern.replace(text) { "${it.groupValues[1]}$to${it.groupValues[2]}" }
    }
}
