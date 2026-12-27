package org.structured_barebone.cmp_project

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** iOS builds only on a Mac, so the seams between Swift, Kotlin and the Xcode settings are checked as text. */
class IosHostRulesTest {
    private val iosApp = File("../iosApp")
    private val kotlin = File("src/iosMain").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }

    @Test
    fun swift_calls_only_kotlin_functions_that_keep_their_name() {
        val called = iosApp.walkTopDown().filter { it.extension == "swift" }
            .flatMap { Regex("""MainViewControllerKt\.(\w+)\(""").findAll(it.readText()) }.map { it.groupValues[1] }.toSet()
        assertTrue(called.isNotEmpty(), "No Kotlin calls found; the scan is broken")

        val unknown = called.filter { !Regex("""(?m)^fun $it\(""").containsMatchIn(kotlin) }
        assertTrue(unknown.isEmpty(), "Swift calls functions that iosMain does not have: $unknown")
        // Kotlin/Native exports names of these Objective-C families with a "do" prefix (initX becomes doInitX).
        val renamed = called.filter { Regex("""(alloc|copy|init|mutableCopy|new)([^a-z].*)?""").matches(it) }
        assertTrue(renamed.isEmpty(), "Kotlin/Native exports these functions under another name: $renamed")
    }

    @Test
    fun every_swift_file_that_calls_kotlin_imports_the_framework() {
        val calling = iosApp.walkTopDown().filter { it.extension == "swift" && "MainViewControllerKt." in it.readText() }.toList()
        assertTrue(calling.isNotEmpty(), "No Kotlin calls found; the scan is broken")

        // An import counts for its own file only.
        val without = calling.filter { !Regex("""(?m)^import ComposeApp\s*$""").containsMatchIn(it.readText()) }.map { it.name }
        assertTrue(without.isEmpty(), "These files call Kotlin without `import ComposeApp`: $without")
    }

    @Test
    fun every_setting_in_the_info_plist_has_a_default() {
        val used = Regex("""\$\((APP_\w+)\)""").findAll(File(iosApp, "iosApp/Info.plist").readText()).map { it.groupValues[1] }.toSet()
        val defaults = File(iosApp, "Configuration/Config.xcconfig").readText()

        assertTrue(used.isNotEmpty(), "No app settings in Info.plist; the scan is broken")
        val missing = used.filter { !Regex("""(?m)^$it\s*=""").containsMatchIn(defaults) }
        assertTrue(missing.isEmpty(), "Info.plist uses settings that Config.xcconfig does not define: $missing")
    }
}
