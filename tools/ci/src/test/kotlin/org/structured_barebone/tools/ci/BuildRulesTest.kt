package org.structured_barebone.tools.ci

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Keeps new modules covered: CI finds their tests by task name, and their targets come from the shared plugin.
 * Also keeps the settings of a product alive on their way through the release workflow.
 */
class BuildRulesTest {
    private val root = File("../..").canonicalFile

    @Test
    fun ciNamesNoModuleInItsTestTasks() {
        val workflow = File(root, LocalCi.WORKFLOW).readText()
        assertTrue(Regex("gradlew [^\\n]*\\bjvmTest\\b").containsMatchIn(workflow), "no jvmTest step found; the scan is broken")
        val listed = Regex(":[\\w:-]+:(?:jvmTest|test|testAndroidHostTest|iosSimulatorArm64Test)\\b").findAll(workflow).map { it.value }.toList()
        assertEquals(emptyList(), listed, "a listed module hides the tests of the modules that are not listed")
    }

    @Test
    fun everyMultiplatformLibraryUsesTheSharedPlugin() {
        val modules = Regex("(?m)^include\\(\"([^\"]+)\"\\)").findAll(File(root, "settings.gradle.kts").readText())
            .map { File(root, it.groupValues[1].trim(':').replace(':', '/')) }
            .filter { File(it, "src/commonMain").isDirectory }.toList()
        assertTrue(modules.isNotEmpty(), "no multiplatform module found; the scan is broken")
        val without = modules.filterNot { "id(\"kmp-library\")" in File(it, "build.gradle.kts").readText() }.map { it.name }
        assertEquals(emptyList(), without, "apply id(\"kmp-library\") instead of repeating targets and SDK levels")
    }

    /** The release workflow passes an empty variable for a repository variable nobody defined. */
    @Test
    fun anEmptyVariableLeavesTheSettingInGradleProperties() {
        val reads = Regex("environmentVariable\\([^)]*\\)(.{0,30})").findAll(File(root, "build.gradle.kts").readText()).toList()
        assertTrue(reads.isNotEmpty(), "no environment variable found; the scan is broken")
        assertEquals(emptyList(), reads.filterNot { it.groupValues[1].startsWith(".filter { it.isNotEmpty() }") }.map { it.value })
    }

    // setup:if desktop
    /** Git Bash turns a value that starts with '/' into a Windows path when it starts Java, and the build refuses that. */
    @Test
    fun gitBashLeavesTheLinkPathsAlone() {
        val steps = File(root, ".github/workflows/release.yml").readText().split("\n      - ").filter { "shell: bash" in it && "gradlew" in it }
        assertTrue(steps.isNotEmpty(), "no Gradle step in Git Bash found; the scan is broken")
        assertEquals(emptyList(), steps.filterNot { "MSYS2_ENV_CONV_EXCL: APP_LINK_PATHS" in it }.map { it.lineSequence().first() })
    }
    // setup:end
}
