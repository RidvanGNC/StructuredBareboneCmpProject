package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.Modules
import org.structured_barebone.tools.setup.ProjectFiles
import org.structured_barebone.tools.setup.Regions
import org.structured_barebone.tools.setup.SetupError

/** Makes the files of a [product] from those of this repository. Works in memory; an error means nothing was written. */
class ProductFiles(private val product: Product) {
    fun from(template: ProjectFiles): ProjectFiles {
        val files = template.copy()
        chooseModules(files)
        leaveOut(files)
        writeSettings(files)
        files.write("README.md", ProductReadme(product).text())
        TemplateNames(product).replaceIn(files)

        val left = TemplateNames.findIn(files)
        if (left.isNotEmpty()) {
            throw SetupError("The name of the template would be left in these places; see tools/setup/README.md:\n${left.joinToString("\n")}")
        }
        return files
    }

    private fun chooseModules(files: ProjectFiles) {
        val modules = Modules(files)
        val (chosen, others) = modules.names().partition { it in product.modules }
        // A module may need another one that is left out as well, so those nobody needs go first.
        var waiting = others
        while (waiting.isNotEmpty()) {
            val problems = mutableMapOf<String, SetupError>()
            val rest = waiting.filter { name ->
                try {
                    false.also { modules.delete(name) }
                } catch (e: SetupError) {
                    problems[name] = e
                    true
                }
            }
            if (rest.size == waiting.size) throw problems.getValue(rest.first())
            waiting = rest
        }
        chosen.forEach(modules::add)
        files.texts().forEach { (path, text) ->
            files.write(path, Regions.resolve(path, text) { condition ->
                when (condition) {
                    in chosen -> Regions.Decision.KEEP
                    in Regions.RESERVED -> if (isWanted(condition)) Regions.Decision.KEEP else Regions.Decision.DROP
                    else -> throw SetupError("$path: unknown condition in 'setup:if $condition'")
                }
            })
        }
    }

    private fun isWanted(condition: String): Boolean = when (condition) {
        "template" -> false
        "maintenance" -> product.maintenance
        else -> product.platforms.any { it.key == condition }
    }

    private fun leaveOut(files: ProjectFiles) {
        val unwanted = PATHS.filterKeys { condition -> if (condition in Regions.RESERVED) !isWanted(condition) else condition !in product.modules }
            .values.flatten() + if (product.platforms == setOf(Platform.IOS)) INSTALLER_PATHS else emptyList()
        unwanted.forEach { path ->
            if (path !in files.paths && !files.existsIn(path)) throw SetupError("$path not found; correct the list in ProductFiles.kt")
            files.delete(path)
        }
    }

    private fun writeSettings(files: ProjectFiles) {
        val values = mapOf(
            "app.id" to product.id,
            "app.name" to product.name,
            "apiBaseUrl" to product.backend,
            "accountMode" to product.accounts,
            "defaultLanguage" to product.language,
            "desktop.upgradeUuid" to if (Platform.DESKTOP in product.platforms) product.upgradeUuid.toString() else null,
        )
        val text = values.entries.fold(files.text(SETTINGS)) { text, (key, value) ->
            val line = Regex("""(?m)^${Regex.escape(key)}=.*$""")
            when {
                value == null -> text
                line.findAll(text).count() == 1 -> line.replace(text) { "$key=${escaped(value)}" }
                else -> throw SetupError("$SETTINGS: expected one line `$key=`")
            }
        }
        files.write(SETTINGS, text)
    }

    /** Gradle reads the file as ISO 8859-1. */
    private fun escaped(value: String) = value.map { if (it.code < 128) it.toString() else "\\u%04X".format(it.code) }.joinToString("")

    companion object {
        private const val SETTINGS = "gradle.properties"
        private const val CODE = "org/structured_barebone"
        private const val TOOLS = "tools/ci/src/main/kotlin/$CODE/tools/ci"
        private const val TOOL_TESTS = "tools/ci/src/test/kotlin/$CODE/tools/ci"

        /** What a condition of [Regions] stands for besides the marked lines. */
        private val PATHS = mapOf(
            "template" to listOf(
                "LICENSE",
                "docs/images",
                "docs/readme",
                "tools/setup/src/main/kotlin/$CODE/tools/setup/product",
                "tools/setup/src/test/kotlin/$CODE/tools/setup/product",
                "data/src/jvmMain/kotlin/$CODE/data/implementation/LegacyDesktopData.kt",
                "data/src/jvmTest/kotlin/$CODE/data/implementation/LegacyDesktopDataTest.kt",
            ),
            "android" to listOf("androidApp"),
            "desktop" to listOf("desktopApp"),
            "ios" to listOf(
                "iosApp",
                "gradle/ios-config.gradle.kts",
                "composeApp/src/jvmTest/kotlin/$CODE/cmp_project/IosHostRulesTest.kt",
            ),
            "maintenance" to listOf(
                "scripts/maintenance.cmd",
                ".claude/skills/cmp-maintenance",
                "tools/ci/gradle",
            ) + listOf(
                "ClaudeResult", "DependencyFiles", "Http", "Maintenance", "MaintenanceRecord", "MaintenanceReport", "Osv",
                "ResolvedModules", "UpdatePolicy", "UpdateScanner", "Version",
            ).map { "$TOOLS/$it.kt" } + listOf("DependencyFilesTest", "MaintenanceFilesTest", "UpdatePolicyTest").map { "$TOOL_TESTS/$it.kt" },
            "tenant" to listOf("docs/tenant-architecture.md", "contracts/tenant-api.openapi.yaml"),
            "device" to listOf("contracts/backend/v1.devices.json"),
        )

        /** The release workflow builds files for Android and Windows only. */
        private val INSTALLER_PATHS = listOf(".github/workflows/release.yml", "docs/release.md")
    }
}
