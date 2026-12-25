package org.structured_barebone.tools.ci

import java.io.File
import java.io.IOException
import java.time.Duration

/** The dependencies the build really resolves: every Gradle configuration (through an init script) and `package-lock.json`. */
object ResolvedModules {
    private const val INIT_SCRIPT = "tools/ci/gradle/resolved-modules.init.gradle.kts"

    /** Resolves [checkout] with the init script of [toolRoot]. Throws when any configuration does not resolve. */
    fun read(toolRoot: File, checkout: File, log: File, environment: Map<String, String?>, daemon: Boolean = false): Map<PackageVersion, Scope> {
        val dir = File(log.absoluteFile.parentFile, log.nameWithoutExtension).apply { deleteRecursively(); mkdirs() }
        try {
            val code = stream(
                checkout,
                listOf(
                    gradlew(checkout), "writeResolvedModules", "-I", File(toolRoot, INIT_SCRIPT).path, "-PresolvedModulesDir=${dir.path}",
                    if (daemon) "--daemon" else "--no-daemon", "--no-configuration-cache", "--console=plain", "-q",
                ),
                log, environment, timeout = Duration.ofMinutes(45),
            )
            if (code != 0) throw IOException("Gradle could not resolve the build (exit $code)")
            val failures = files(dir, "failures.txt").flatMap { it.readLines() }.filter { it.isNotBlank() }
            if (failures.isNotEmpty()) {
                log.appendText(failures.joinToString("\n", postfix = "\n"))
                throw IOException("${failures.size} Gradle dependencies did not resolve, first: ${failures.first().take(200)}")
            }
            val result = linkedMapOf<PackageVersion, Scope>()
            for ((file, scope) in listOf("shipped.txt" to Scope.SHIPPED, "build.txt" to Scope.BUILD)) {
                val modules = files(dir, file).flatMap { it.readLines() }.filter { it.isNotBlank() }.distinct()
                if (modules.isEmpty()) throw IOException("the $file list is empty: the scan did not see the build")
                for (line in modules) result.putIfAbsent(PackageVersion("Maven", line.substringBeforeLast(':'), line.substringAfterLast(':')), scope)
            }
            DependencyFiles.readPackageLock(File(checkout, PACKAGE_LOCK).readText()).sortedBy { it.third }.forEach { (name, version, dev) ->
                result.putIfAbsent(PackageVersion("npm", name, version), if (dev) Scope.NPM_DEV else Scope.NPM)
            }
            return result
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun files(dir: File, name: String) = dir.listFiles().orEmpty().map { File(it, name) }.filter { it.isFile }
}

val isWindows = System.getProperty("os.name").startsWith("Windows")
fun gradlew(checkout: File): String = File(checkout, if (isWindows) "gradlew.bat" else "gradlew").path
val npm = if (isWindows) "npm.cmd" else "npm"
