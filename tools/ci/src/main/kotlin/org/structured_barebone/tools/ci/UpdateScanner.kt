package org.structured_barebone.tools.ci

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class Kind { GRADLE, WRAPPER, ACTION }

/** One dependency with a newer version. [current] and [target] are version texts; [currentSha]/[targetSha] only for actions. */
data class Candidate(
    val kind: Kind,
    val name: String,
    val current: String,
    val target: String?,
    val decision: Decision,
    val reason: String,
    val security: Boolean,
    val currentSha: String? = null,
    val targetSha: String? = null,
)

data class ScanResult(val candidates: List<Candidate>, val skipped: List<String>)

/** Compares the version catalog, the Gradle wrapper and the pinned actions with their registries. */
class UpdateScanner(private val root: File, private val now: Instant = Instant.now()) {
    private val skipped = java.util.Collections.synchronizedList(mutableListOf<String>())

    fun scan(): ScanResult {
        val sources = listOf(::gradle, ::wrapper, ::actions)
        return ScanResult(sources.parallelMap { it() }.flatten().sortedWith(compareBy({ it.kind }, { it.name })), skipped.sorted())
    }

    /** One dependency with what its registries say. */
    private inner class Subject(
        val kind: Kind,
        val name: String,
        val current: Version,
        val versions: List<Version>,
        val vulnerable: Set<String>,
        val published: (Version) -> Instant?,
        val license: (Version) -> String?,
    ) {
        fun decide(missing: (Version) -> String? = { null }): List<Choice> =
            UpdatePolicy.decide(current, versions, { it.text.removePrefix("v") in vulnerable }, published, now, missing).map { choice ->
                val before = license(current)
                val after = choice.target?.let(license)
                val changed = choice.decision == Decision.APPLY && before != null && after != null && before != after
                if (changed) choice.copy(decision = Decision.DECISION, reason = "license changed: $before -> $after") else choice
            }

        fun candidates(choices: List<Choice> = decide()) =
            choices.map { Candidate(kind, name, current.text, it.target?.text, it.decision, it.reason, it.security) }
    }

    /** Null, and a line in the report, when [currentText] cannot be compared. */
    private fun subject(
        kind: Kind,
        name: String,
        currentText: String,
        available: List<Version>,
        osv: List<Pair<String, String>>,
        published: (Version) -> Instant?,
        license: (Version) -> String? = { null },
    ): Subject? {
        val current = Version.parse(currentText)
        if (current == null || !current.isStable) {
            skipped += "$name $currentText: not a single stable version"
            return null
        }
        val versions = available.filter { it.isStable && it > current } + current
        val vulnerable = Osv.query(osv.flatMap { (ecosystem, pkg) -> versions.map { PackageVersion(ecosystem, pkg, it.text.removePrefix("v")) } })
            .keys.map { it.version }.toSet()
        return Subject(kind, name, current, versions, vulnerable, published, license)
    }

    private fun gradle(): List<Candidate> {
        val (versions, inline) = DependencyFiles.readCatalog(File(root, CATALOG).readText())
        inline.forEach { skipped += "$it: no version.ref in the catalog" }
        val (used, unused) = versions.partition { it.modules.isNotEmpty() }
        unused.forEach { skipped += "${it.key} ${it.version}: no module uses this version" }
        val repositories = used.flatMap { it.modules }.distinct().parallelMap { it to MavenSource.repository(it) }.toMap()
        val subjects = used.parallelMap { entry ->
            // A shared version moves only to a release every one of its modules has.
            val available = entry.modules.map { MavenSource.versions(repositories.getValue(it), it).toSet() }
                .reduce { a, b -> a intersect b }.toList()
            val first = entry.modules.first()
            subject(
                Kind.GRADLE, entry.key, entry.version, available,
                entry.modules.filterNot { it.plugin }.map { "Maven" to it.coordinate },
                published = { MavenSource.published(repositories.getValue(first), first, it) },
                license = { MavenSource.license(repositories.getValue(first), first, it) },
            )
        }.filterNotNull().associateBy { it.name }

        val comparable = used.filter { it.key in subjects }.associateBy { it.key }
        val known = mutableMapOf<Pair<String, Version>, Map<String, Version>>()
        fun needs(name: String, release: Version) = known.getOrPut(name to release) {
            DependencyFiles.neededVersions(comparable.getValue(name), comparable.values) { MavenSource.pom(repositories.getValue(it), it, release) }
        }
        return UpdatePolicy.decideTogether(subjects.mapValues { it.value.current }, ::needs) { name, missing -> subjects.getValue(name).decide(missing) }
            .flatMap { (name, choices) -> subjects.getValue(name).candidates(choices) }
    }

    private fun wrapper(): List<Candidate> {
        val current = DependencyFiles.readWrapperVersion(File(root, WRAPPER).readText()) ?: throw IOException("no Gradle version in $WRAPPER")
        val url = "https://services.gradle.org/versions/all"
        val releases = Json.parseToJsonElement(Http.get(url) ?: throw IOException("$url: not found")).jsonArray.map { it.jsonObject }
            .filter { it.text("snapshot") == "false" && it.text("broken") == "false" }
            .mapNotNull { release -> Version.parse(release.text("version").orEmpty())?.let { it to release.text("buildTime").orEmpty() } }
            .toMap()
        val format = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
        return subject(
            Kind.WRAPPER, "gradle", current, releases.keys.toList(), listOf("Maven" to "org.gradle:gradle-core"),
            published = { LocalDateTime.parse(releases.getValue(it).take(14), format).toInstant(ZoneOffset.UTC) },
        )?.candidates().orEmpty()
    }

    private fun actions(): List<Candidate> {
        val references = File(root, WORKFLOWS).listFiles { file -> file.extension in setOf("yml", "yaml") }.orEmpty()
            .flatMap { DependencyFiles.readActions(it.readText()) }.distinct()
        return references.parallelMap { action ->
            val tags = tags(action.repository)
            val current = tags.filterValues { it == action.sha }.keys.maxOrNull()
            if (current == null) {
                skipped += "${action.repository} ${action.sha.take(8)}: no release tag points at this commit"
                emptyList()
            } else {
                subject(
                    Kind.ACTION, action.repository, current.text, tags.keys.toList(), listOf("GitHub Actions" to action.repository),
                    published = { tag ->
                        Http.get("https://api.github.com/repos/${action.repository}/releases/tags/${tag.text}")
                            ?.let { Json.parseToJsonElement(it).jsonObject.text("published_at") }?.let(Instant::parse)
                    },
                )?.candidates().orEmpty().map { it.copy(currentSha = action.sha, targetSha = it.target?.let { text -> tags.getValue(Version.parse(text)!!) }) }
            }
        }.flatten()
    }

    /** Full release tags (`v1.2.3`) with the commit they point at; annotated tags are peeled. */
    private fun tags(repository: String): Map<Version, String> {
        val result = capture(root, "git", "ls-remote", "--tags", "https://github.com/$repository")
        if (result.code != 0) throw IOException("cannot read the tags of $repository: ${result.output.take(200)}")
        val tags = mutableMapOf<Version, String>()
        val pattern = Regex("^([0-9a-f]{40})\\s+refs/tags/(v?\\d+\\.\\d+\\.\\d+)(\\^\\{})?$")
        result.output.lineSequence().mapNotNull { pattern.find(it.trim()) }.sortedBy { it.groupValues[3].length }
            .forEach { tags[Version.parse(it.groupValues[2])!!] = it.groupValues[1] }
        return tags
    }

    companion object {
        /** Writes every [Decision.APPLY] candidate into the dependency files under [root]. */
        fun apply(root: File, candidates: List<Candidate>) {
            fun edit(path: String, change: (String) -> String) = File(root, path).run { writeText(change(readText())) }
            for (candidate in candidates.filter { it.decision == Decision.APPLY }) {
                val target = candidate.target ?: continue
                when (candidate.kind) {
                    Kind.GRADLE -> edit(CATALOG) { DependencyFiles.setCatalogVersion(it, candidate.name, candidate.current, target) }
                    Kind.WRAPPER -> edit(WRAPPER) { DependencyFiles.setWrapperVersion(it, candidate.current, target) }
                    Kind.ACTION -> workflows(root).forEach { file ->
                        val text = file.readText()
                        val action = ActionReference(candidate.name, candidate.currentSha!!)
                        val changed = DependencyFiles.setAction(text, action, candidate.targetSha!!, target)
                        if (changed != text) file.writeText(changed)
                    }
                }
            }
        }

        /** Whether the files under [root] really carry the target: a later step may have reverted an update. */
        fun isApplied(root: File, candidate: Candidate): Boolean = candidate.decision == Decision.APPLY && when (candidate.kind) {
            Kind.GRADLE -> DependencyFiles.readCatalog(File(root, CATALOG).readText()).first.any { it.key == candidate.name && it.version == candidate.target }
            Kind.WRAPPER -> DependencyFiles.readWrapperVersion(File(root, WRAPPER).readText()) == candidate.target
            Kind.ACTION -> workflows(root).flatMap { DependencyFiles.readActions(it.readText()) }
                .filter { it.repository == candidate.name }.let { uses -> uses.any { it.sha == candidate.targetSha } && uses.none { it.sha == candidate.currentSha } }
        }

        private fun workflows(root: File) = File(root, WORKFLOWS).listFiles { file -> file.extension in setOf("yml", "yaml") }.orEmpty().toList()
    }
}

/** Google Maven, Maven Central and the Gradle plugin portal, in the order settings.gradle.kts uses them. */
object MavenSource {
    private const val GOOGLE = "https://dl.google.com/dl/android/maven2"
    private const val CENTRAL = "https://repo.maven.apache.org/maven2"
    private const val PORTAL = "https://plugins.gradle.org/m2"
    private val googleGroups = Regex("^(androidx|com\\.android|com\\.google)(\\..*)?$")

    fun repository(module: CatalogModule): String {
        val order = listOfNotNull(GOOGLE.takeIf { googleGroups.matches(module.group) }, CENTRAL, PORTAL.takeIf { module.plugin })
        return order.firstOrNull { Http.get(metadataUrl(it, module)) != null } ?: throw IOException("${module.coordinate}: not found in any repository")
    }

    fun versions(repository: String, module: CatalogModule): List<Version> {
        val metadata = Http.get(metadataUrl(repository, module)) ?: throw IOException("${module.coordinate}: no metadata")
        return Regex("<version>([^<]+)</version>").findAll(metadata).mapNotNull { Version.parse(it.groupValues[1]) }.toList()
            .ifEmpty { throw IOException("${module.coordinate}: metadata lists no version") }
    }

    fun published(repository: String, module: CatalogModule, version: Version): Instant? = Http.lastModified(pomUrl(repository, module, version))

    fun license(repository: String, module: CatalogModule, version: Version): String? {
        val licenses = pom(repository, module, version)?.let { Regex("(?s)<licenses>(.*?)</licenses>").find(it) } ?: return null
        return Regex("<name>([^<]+)</name>").findAll(licenses.groupValues[1]).map { it.groupValues[1].trim() }.sorted().joinToString(" + ").ifEmpty { null }
    }

    fun pom(repository: String, module: CatalogModule, version: Version): String? = Http.get(pomUrl(repository, module, version))

    private fun base(repository: String, module: CatalogModule) = "$repository/${module.group.replace('.', '/')}/${module.name}"
    private fun metadataUrl(repository: String, module: CatalogModule) = base(repository, module) + "/maven-metadata.xml"
    private fun pomUrl(repository: String, module: CatalogModule, version: Version) =
        "${base(repository, module)}/${version.text}/${module.name}-${version.text}.pom"
}
