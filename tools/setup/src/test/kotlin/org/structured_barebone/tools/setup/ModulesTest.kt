package org.structured_barebone.tools.setup

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The editing of the three places, on a small project with a `sample` module that is installed and two that are not. */
class ModulesTest {
    private val features = "composeApp/src/commonMain/kotlin/com/example/application/InstalledFeatures.kt"

    private fun module(name: String, declaration: String, dependencies: String = "") = mapOf(
        "packages/$name/build.gradle.kts" to "plugins { id(\"kmp-library\") }\n$dependencies",
        "packages/$name/src/commonMain/kotlin/com/example/packages/$name/Feature.kt" to "package com.example.packages.$name\n\n$declaration\n",
    )

    private fun project(list: String = "listOf(sampleFeature)", more: Map<String, String> = emptyMap()) = ProjectFiles.of(
        mapOf(
            "settings.gradle.kts" to """
                rootProject.name = "Example"
                include(":composeApp")

                // Optional modules.
                include(":packages:tenant")
                include(":packages:account")
                include(":packages:sample")

                include(":data")
            """.trimIndent() + "\n",
            "composeApp/build.gradle.kts" to """
                kotlin {
                    sourceSets {
                        commonMain.dependencies {
                            implementation(libs.compose.ui)
                            api(project(path = ":navigation"))
                            implementation(project(path = ":data"))
                            implementation(project(":packages:sample"))
                            implementation(libs.koin.compose)
                        }
                        jvmTest.dependencies {
                            implementation(project(":packages:account")) // Only the tests install it.
                        }
                    }
                }
            """.trimIndent() + "\n",
            features to """
                package com.example.application

                import com.example.navigation.AppFeatures
                import com.example.packages.sample.sampleFeature

                val installedFeatures = AppFeatures(
                    base = baseFeature,
                    features = LIST,
                )
            """.trimIndent().replace("LIST", list) + "\n",
            "composeApp/src/jvmTest/kotlin/com/example/application/AccountTest.kt" to "import com.example.packages.account.accountFeature\n",
            "composeApp/src/jvmTest/kotlin/com/example/application/AppTest.kt" to "import com.example.data.Something\n",
        ) + module("tenant", "val tenantFeature = AppFeature()") +
            module("account", "fun accountFeature(options: Options = Options()) = AppFeature()") +
            module("sample", "val sampleFeature: AppFeature = AppFeature()") + more,
    )

    private fun assertSame(expected: ProjectFiles, actual: ProjectFiles) =
        assertEquals(emptyList(), actual.changes(expected).map { it.describe() })

    @Test
    fun aModuleIsInstalledAtEveryPlace() {
        val files = project()
        Modules(files).add("account")

        assertTrue(Modules(files).isInstalled("account"))
        assertContains(files.text(features), "features = listOf(accountFeature(), sampleFeature),")
        assertContains(files.text(features), "import com.example.navigation.AppFeatures\nimport com.example.packages.account.accountFeature\nimport com.example.packages.sample")
        assertContains(
            files.text("composeApp/build.gradle.kts"),
            "            implementation(project(\":packages:account\"))\n            implementation(project(\":packages:sample\"))\n",
        )
    }

    @Test
    fun installingTwiceChangesNothing() {
        val once = project().also { Modules(it).add("account") }
        val twice = once.copy().also { Modules(it).add("account") }
        assertSame(once, twice)
    }

    @Test
    fun removingUndoesInstalling() {
        val lists = listOf(
            "emptyList()",
            "listOf(sampleFeature)",
            "listOf(\n        sampleFeature,\n    )",
            "listOf(\n        // The pages of the template.\n        sampleFeature.copy(slots = listOf(a, b)),\n        ownFeature(\"x, y\")\n    )",
        )
        for (list in lists) for (name in listOf("account", "tenant")) {
            val before = project(list)
            val after = before.copy()
            Modules(after).add(name)
            assertTrue(Modules(after).isInstalled(name))
            Modules(after).remove(name)
            if (list.contains("ownFeature")) {
                // The only trace: the list got the closing comma it lacked.
                assertEquals(before.text(features), after.text(features).replace("\"x, y\"),\n", "\"x, y\")\n"))
            } else {
                assertSame(before, after)
            }
        }
    }

    @Test
    fun installingUndoesRemovingTheOnlyModule() {
        val before = project("listOf(\n        sampleFeature,\n    )")
        // The comment stays when the last entry below it goes, and the next one is written there.
        val entry = "                implementation(project(\":packages:sample\"))\n".drop(4)
        val build = before.text("composeApp/build.gradle.kts")
        assertContains(build, entry)
        before.write("composeApp/build.gradle.kts", build.replace(entry, "").replace("(libs.koin.compose)\n", "(libs.koin.compose)\n            // The installed features, see InstalledFeatures.kt.\n$entry"))
        val after = before.copy()
        Modules(after).remove("sample")
        assertFalse(Modules(after).isInstalled("sample"))
        assertContains(after.text(features), "features = emptyList(),")
        assertFalse("packages.sample" in after.text(features))

        Modules(after).add("sample")
        assertSame(before, after)
    }

    @Test
    fun aRemovedModuleStaysInTheBuildAndForTheTests() {
        val files = project()
        Modules(files).remove("account")
        assertSame(project(), files)
        assertContains(files.text("settings.gradle.kts"), ":packages:account")
    }

    @Test
    fun deletingLeavesNoTrace() {
        val mark = "setup" + ":if account"
        val end = "setup" + ":end"
        val files = project(more = mapOf("README.md" to "a\n<!-- $mark -->\nabout accounts\n<!-- $end -->\nb\n", "docs/guide.md" to "see packages/account\n"))
        Modules(files).add("account")

        val mentions = Modules(files).delete("account")

        assertEquals(listOf("docs/guide.md"), mentions)
        assertEquals("a\nb\n", files.text("README.md"))
        assertFalse(files.existsIn("packages/account"))
        assertFalse("composeApp/src/jvmTest/kotlin/com/example/application/AccountTest.kt" in files.paths, "the test about the module goes with it")
        assertTrue("composeApp/src/jvmTest/kotlin/com/example/application/AppTest.kt" in files.paths)
        assertEquals(emptyList(), files.texts().filter { ":packages:account" in it.second || "packages.account" in it.second })
        assertContains(files.text(features), "listOf(sampleFeature)")
    }

    @Test
    fun aModuleOthersNeedIsNotDeleted() {
        val more = module("shop", "val shopFeature = AppFeature()", "kotlin { sourceSets { commonMain.dependencies {\n    api(project(\":packages:account\"))\n} } }\n")
        val error = assertFailsWith<SetupError> { Modules(project(more = more)).delete("account") }
        assertEquals("packages/account is needed by packages/shop", error.message)
    }

    @Test
    fun aModuleTheAppUsesItselfIsNotTakenAway() {
        val page = "composeApp/src/commonMain/kotlin/com/example/application/Page.kt"
        val files = project(more = mapOf(page to "import com.example.packages.sample.Thing\n"))
        for (action in listOf(Modules(files)::remove, { name: String -> Modules(files).delete(name) })) {
            assertContains(assertFailsWith<SetupError> { action("sample") }.message!!, page)
        }
    }

    /** Two modules that replace the same part of the app; one of them says so. */
    @Test
    fun modulesThatExcludeEachOtherAreNotInstalledTogether() {
        val badge = module("badge", "val badgeFeature = AppFeature(\n    FeatureModule(\"badge\", excludes = setOf(\"account\", \"unknown\")),\n)")
        for ((first, second) in listOf("account" to "badge", "badge" to "account")) {
            val files = project(more = badge).also { Modules(it).add(first) }
            val before = files.copy()

            val message = assertFailsWith<SetupError> { Modules(files).add(second) }.message!!

            assertContains(message, "packages/badge and packages/account cannot be in one app")
            assertContains(message, "module remove $first")
            assertSame(before, files)
            Modules(files).remove(first)
            Modules(files).add(second)
            assertTrue(Modules(files).isInstalled(second))
        }
        assertEquals(setOf("account", "sample", "tenant"), Modules(project(more = badge)).combinable().toSet())
    }

    @Test
    fun anUnexpectedPlaceIsNamedWithItsLine() {
        val list = project(list = "myFeatures()")
        assertContains(assertFailsWith<SetupError> { Modules(list).add("account") }.message!!, "$features:6: expected `features = emptyList()`")

        val build = project().also { it.write("composeApp/build.gradle.kts", "kotlin {\n}\n") }
        assertContains(assertFailsWith<SetupError> { Modules(build).add("account") }.message!!, "composeApp/build.gradle.kts:1: no `commonMain.dependencies {`")
    }

    @Test
    fun aModuleWithoutItsFeatureCannotBeInstalled() {
        val files = project(more = module("shop", "internal val shopFeature = AppFeature()"))
        assertContains(assertFailsWith<SetupError> { Modules(files).add("shop") }.message!!, "no public `shopFeature`")
        assertContains(assertFailsWith<SetupError> { Modules(files).add("unknown") }.message!!, "Modules here: account, sample, shop, tenant")
    }

    @Test
    fun aNewFeatureIsInstalledAndGoesWithoutATrace() {
        val before = project()
        val after = before.copy()
        FeatureTemplate("field-notes", Modules(after).basePackage).write(after)
        Modules(after).add("field-notes")

        assertTrue(Modules(after).isInstalled("field-notes"))
        assertContains(after.text(features), "import com.example.packages.field_notes.fieldNotesFeature")
        assertContains(after.text("settings.gradle.kts"), "include(\":packages:sample\")\ninclude(\":packages:field-notes\")\n")
        assertFailsWith<SetupError> { FeatureTemplate("field-notes", "com.example").write(after) }

        Modules(after).delete("field-notes")
        assertSame(before, after)
    }

    @Test
    fun namesThatCannotBeAPackageAreRefused() {
        listOf("", "Notes", "2nd", "a--b", "a-", "new", "object", "android", "template", "../x", "a".repeat(41), "build", "con", "base").forEach { name ->
            assertFailsWith<SetupError>("name '$name'") { FeatureTemplate.checkName(name) }
        }
        listOf("notes", "field-notes", "notes2").forEach(FeatureTemplate::checkName)
    }
}
