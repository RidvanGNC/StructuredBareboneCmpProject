package org.structured_barebone.tools.setup.product

/** The first page of a product: what it is, how to start it, where its settings are. */
class ProductReadme(private val product: Product) {
    fun text(): String = listOf(introduction(), start(), settings(), modules(), documents()).joinToString("\n\n") + "\n"

    private fun introduction() = """
        # ${product.name}

        One Kotlin Multiplatform and Compose application for ${product.platforms.joinToString { it.title }}. Application id: `${product.id}`.
    """.trimIndent()

    private fun start(): String {
        val commands = listOfNotNull(
            "./gradlew :desktopApp:run                 # desktop".takeIf { Platform.DESKTOP in product.platforms },
            "./gradlew :androidApp:installDebug        # Android device or emulator".takeIf { Platform.ANDROID in product.platforms },
            "./gradlew generateIosConfig               # iOS: then open iosApp/iosApp.xcodeproj on a Mac".takeIf { Platform.IOS in product.platforms },
            "./gradlew jvmTest test                    # tests",
        )
        val withoutAndroid = "\nThe shared modules still have their Android target, so a full build needs the Android SDK; an app for Android is not part of this project."
            .takeIf { Platform.ANDROID !in product.platforms }.orEmpty()
        return "## Start\n\nNeeds JDK 17 or newer and the Android SDK. On Windows write `gradlew.bat` for `./gradlew`.\n\n" +
            "```bash\n${commands.joinToString("\n")}\n```\n" + withoutAndroid +
            "\nBefore a commit, run the tasks in `.github/workflows/ci.yml`."
    }

    private fun settings() = """
        ## Settings

        `gradle.properties` holds the name, id, backend address, account mode and first language; `-P<name>=...` or an `APP_*`
        environment variable overrides them. Secrets never go into a file of this repository.

        The id${if (Platform.DESKTOP in product.platforms) " and `desktop.upgradeUuid` (Windows installer)" else ""} must not change after the first release: installed apps would lose their data or not update.
    """.trimIndent()

    private fun modules() = """
        ## Optional modules

        Installed: ${product.modules.joinToString { "[$it](packages/$it/README.md)" }.ifEmpty { "none" }}.

        ```bash
        scripts/setup.sh module list               # Windows: scripts\setup.cmd
        scripts/setup.sh feature new field-notes   # a new page with view model, texts and tests
        scripts/setup.sh module remove field-notes --delete
        ```
    """.trimIndent()

    private fun documents() = listOfNotNull(
        "## Documents\n",
        "- [Architecture decisions](docs/architecture-decisions.md)",
        "- [Navigation and features](navigation/README.md)",
        "- [Tenants](docs/tenant-architecture.md)".takeIf { "tenant" in product.modules },
        "- [API contracts](contracts/README.md)",
        "- [Release](docs/release.md)".takeIf { product.platforms != setOf(Platform.IOS) },
        "- [Versions](VERSIONING.md)",
        "- [Weekly maintenance](tools/ci/README.md)".takeIf { product.maintenance },
        "- [Instructions for AI contributors](AGENTS.md)",
    ).joinToString("\n")
}
