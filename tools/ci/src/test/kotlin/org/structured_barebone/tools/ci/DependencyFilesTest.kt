package org.structured_barebone.tools.ci

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DependencyFilesTest {
    private val catalog = """
        [versions]
        minSdk = "24"
        ktor = "3.6.1" #Ktor
        serialization = "3.6.1"

        [libraries]
        # comment = { module = "x:y", version.ref = "ktor" }
        ktor-core = { module = "io.ktor:ktor-client-core", version.ref = "ktor" }
        ktor-cio = { group = "io.ktor", name = "ktor-client-cio", version.ref = "ktor" }
        fixed = { module = "a:b", version = "1.0" }
        json ={ module = "org.x:json", version.ref = "serialization" }

        [plugins]
        ktorPlugin = { id = "io.ktor.plugin", version.ref = "ktor" }
    """.trimIndent().replace("\n", "\r\n")

    @Test
    fun catalogGroupsModulesByVersionKey() {
        val (versions, inline) = DependencyFiles.readCatalog(catalog)
        assertEquals(listOf("minSdk", "ktor", "serialization"), versions.map { it.key })
        assertEquals(emptyList(), versions[0].modules)
        assertEquals(
            listOf("io.ktor:ktor-client-core", "io.ktor:ktor-client-cio", "io.ktor.plugin:io.ktor.plugin.gradle.plugin"),
            versions[1].modules.map { it.coordinate },
        )
        assertEquals(listOf("fixed"), inline)
    }

    @Test
    fun aPublishedPomNamesTheVersionsOfOtherCatalogEntries() {
        val versions = DependencyFiles.readCatalog(catalog).first
        fun dependency(group: String, name: String, version: String?, scope: String) =
            "<dependency><groupId>$group</groupId>\n<artifactId>$name</artifactId>${version?.let { "<version>$it</version>" }.orEmpty()}<scope>$scope</scope></dependency>"
        val poms = mapOf(
            "ktor-client-core" to dependency("org.x", "json", "3.7.0", "runtime") + dependency("io.ktor", "ktor-client-cio", "9.0.0", "runtime"),
            "ktor-client-cio" to "<dependencyManagement><dependencies>" + dependency("org.x", "json", "9.0.0", "import") + "</dependencies></dependencyManagement>" +
                dependency("org.x", "json", "3.10.0", "compile") + dependency("org.x", "json", "9.0.0", "test") +
                dependency("org.x", "json", null, "runtime") + dependency("org.other", "json", "9.0.0", "runtime"),
        )
        val needed = DependencyFiles.neededVersions(versions.first { it.key == "ktor" }, versions) { poms.getValue(it.name) }
        assertEquals(mapOf("serialization" to "3.10.0"), needed.mapValues { it.value.text })
    }

    /** Libraries name kotlin-stdlib, which the catalog does not have. */
    @Test
    fun aPomThatNamesAnyKotlinArtifactNeedsThatKotlin() {
        val versions = DependencyFiles.readCatalog(
            """
            [versions]
            kotlin = "2.5.0"
            ktor = "3.6.1"
            [libraries]
            kotlin-test = { module = "org.jetbrains.kotlin:kotlin-test", version.ref = "kotlin" }
            ktor-core = { module = "io.ktor:ktor-client-core", version.ref = "ktor" }
            """.trimIndent(),
        ).first
        val pom = "<dependency><groupId>org.jetbrains.kotlin</groupId><artifactId>kotlin-stdlib</artifactId><version>2.6.0</version></dependency>" +
            "<dependency><groupId>org.jetbrains.kotlinx</groupId><artifactId>kotlinx-io-core</artifactId><version>9.0.0</version></dependency>"
        fun needed(key: String) = DependencyFiles.neededVersions(versions.first { it.key == key }, versions) { pom }.mapValues { it.value.text }

        assertEquals(mapOf("kotlin" to "2.6.0"), needed("ktor"))
        assertEquals(emptyMap(), needed("kotlin"))
    }

    @Test
    fun catalogEditTouchesOneKeyAndKeepsTheLayout() {
        assertEquals(catalog.replace("ktor = \"3.6.1\" #Ktor", "ktor = \"3.7.0\" #Ktor"), DependencyFiles.setCatalogVersion(catalog, "ktor", "3.6.1", "3.7.0"))
        assertFailsWith<IllegalStateException> { DependencyFiles.setCatalogVersion(catalog, "ktor", "9.9.9", "3.7.0") }
    }

    @Test
    fun wrapperVersion() {
        val text = "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.8.2-bin.zip\n"
        assertEquals("9.8.2", DependencyFiles.readWrapperVersion(text))
        assertEquals(text.replace("9.8.2", "9.9.1"), DependencyFiles.setWrapperVersion(text, "9.8.2", "9.9.1"))
    }

    @Test
    fun actionsKeepTheirSubPathAndGetTheFullVersionComment() {
        val old = "a".repeat(40)
        val new = "b".repeat(40)
        val text = "  - uses: gradle/actions/setup-gradle@$old # v6\r\n  - uses: actions/checkout@$old # v7\r\n    uses: ./.github/workflows/ci.yml\r\n"
        assertEquals(setOf(ActionReference("gradle/actions", old), ActionReference("actions/checkout", old)), DependencyFiles.readActions(text))
        assertEquals(
            text.replace("setup-gradle@$old # v6", "setup-gradle@$new # v6.5.0"),
            DependencyFiles.setAction(text, ActionReference("gradle/actions", old), new, "v6.5.0"),
        )
    }
}
