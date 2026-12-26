// Writes the external modules every project resolves into temporary files the vulnerability scan reads (tools/ci/README.md).
// The repository's build files are not changed and no dependency locking is enabled.
//
//   ./gradlew writeResolvedModules -I tools/ci/gradle/resolved-modules.init.gradle.kts -PresolvedModulesDir=/abs/dir --no-configuration-cache
//
// Output per project: <dir>/<project>/shipped.txt (runtime and compile classpaths of app code) and build.txt (build scripts,
// lint, compiler plugins, test and dev tooling), plus failures.txt (configurations that did not resolve).
// Any failure stops the scan, so a partial result never reads as "no findings".
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult

// Tooling that never ends up in a released app, matched before the shipped patterns.
val toolingPattern = Regex("(?i)test|lint|hotreload|kotlinCompiler|kotlinBuildTools|commonizer|swiftExport|swiftPM")
val devSourceSetPattern = Regex("Dev[A-Z]|^allDev|^jvmDev")
val shippedPattern = Regex("(RuntimeClasspath|CompileClasspath|CompileKlibraries|DependenciesMetadata|CInterop|CompilationApi)$")

fun scopeOf(configurationName: String): String = when {
    configurationName.startsWith("buildscript-") -> "build"
    toolingPattern.containsMatchIn(configurationName) -> "build"
    devSourceSetPattern.containsMatchIn(configurationName) -> "build"
    shippedPattern.containsMatchIn(configurationName) -> "shipped"
    else -> "build"
}

// The script also runs for the included build (build-logic). That one ships nothing and takes its plugins from the root
// build's classpath, which is read here, so only the root build is written.
if (gradle.parent == null) {
    val resolvedModulesDir: String = gradle.startParameter.projectProperties["resolvedModulesDir"]
        ?: throw GradleException("pass -PresolvedModulesDir=<absolute directory>")

    gradle.allprojects {
        val project = this
        tasks.register("writeResolvedModules") {
            notCompatibleWithConfigurationCache("reads every resolvable configuration at execution time")
            doLast {
                val modules = mapOf("shipped" to sortedSetOf<String>(), "build" to sortedSetOf<String>())
                val failures = mutableListOf<String>()
                val configurations =
                    project.buildscript.configurations.filter { it.isCanBeResolved }.map { "buildscript-${it.name}" to it } +
                        project.configurations.filter { it.isCanBeResolved }.map { it.name to it }
                for ((name, configuration) in configurations) {
                    try {
                        val result = configuration.incoming.resolutionResult
                        result.allDependencies.filterIsInstance<UnresolvedDependencyResult>().forEach {
                            failures += "$name: ${it.attempted.displayName}: ${it.failure.message?.lineSequence()?.firstOrNull()}"
                        }
                        val target = modules.getValue(scopeOf(name))
                        result.allComponents.forEach { component ->
                            val id = component.id
                            if (id is ModuleComponentIdentifier) target += "${id.group}:${id.module}:${id.version}"
                        }
                    } catch (e: Exception) {
                        failures += "$name: ${e.javaClass.simpleName}: ${e.message?.lineSequence()?.firstOrNull()}"
                    }
                }
                val dir = File(resolvedModulesDir, project.path.trim(':').replace(':', '_').ifEmpty { "root" })
                dir.mkdirs()
                for ((scope, coordinates) in modules) {
                    File(dir, "$scope.txt").writeText(coordinates.joinToString("") { "$it\n" })
                }
                File(dir, "failures.txt").writeText(failures.joinToString("") { "$it\n" })
                println(
                    "resolved-modules ${project.path}: shipped=${modules.getValue("shipped").size} " +
                        "build=${modules.getValue("build").size} configurations=${configurations.size} failures=${failures.size}",
                )
            }
        }
    }
}
