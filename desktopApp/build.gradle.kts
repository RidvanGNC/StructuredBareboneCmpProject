import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.UUID

val desktopVersionName = providers.environmentVariable("APP_VERSION_NAME")
    .orElse(providers.gradleProperty("app.version.name"))
    .map { it.substringBefore("-") }

// Optional branding from gradle/brand.gradle.kts; empty when that file was removed.
@Suppress("UNCHECKED_CAST")
val brand = rootProject.extra["brandValues"] as Map<String, String>

// Backend root URL. Without it the app runs on fixture data.
val apiBaseUrl = providers.environmentVariable("APP_API_BASE_URL").filter { it.isNotEmpty() }
    .orElse(providers.gradleProperty("apiBaseUrl"))
    .orElse("")

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val desktopApplicationId: String = brand["applicationId"] ?: providers.gradleProperty("app.id").get()

// The code in gradle.properties belongs to the id there. With it, the installer of a brand with another id would replace that app.
val desktopUpgradeUuid: String? = brand["upgradeUuid"]
    ?: providers.gradleProperty("desktop.upgradeUuid").orNull?.ifBlank { null }?.also { UUID.fromString(it) }
        ?.takeIf { desktopApplicationId == providers.gradleProperty("app.id").get() }

// setup:if template
// Only the template itself takes over the data under the old shared names unasked (see README.md); an app with an
// id of its own, from a brand file or from gradle.properties, would get the session of another product.
val adoptsLegacyData = desktopApplicationId == "org.structured_barebone.cmp_project" ||
    brand["adoptLegacyDesktopData"].toBoolean()

// setup:end
// What the app has to know about its build. A file in the jar rather than system properties, so it is there
// for every way to start the app (Gradle, IDE, installer).
val appProperties = tasks.register<WriteProperties>("writeAppProperties") {
    destinationFile.set(layout.buildDirectory.file("app-properties/app.properties"))
    encoding = "UTF-8"
    property("applicationId", desktopApplicationId)
    // setup:if template
    property("adoptsLegacyData", adoptsLegacyData.toString())
    // setup:end
    property("name", brand["productName"] ?: providers.gradleProperty("app.name").get())
    // The server reads the app version from the X-Client-Version header (see AppInfo).
    property("version", desktopVersionName)
    property("apiBaseUrl", apiBaseUrl)
    property("updateUrl", rootProject.extra["updateUrl"].toString())
    property("accountMode", rootProject.extra["accountMode"].toString())
    property("offlineNotice", rootProject.extra["offlineNotice"].toString())
    property("linkHost", rootProject.extra["linkHost"].toString())
    property("linkScheme", rootProject.extra["linkScheme"].toString())
    property("defaultLanguage", rootProject.extra["defaultLanguage"].toString())
    property("windowSize", providers.gradleProperty("desktop.window.size"))
    property("windowMinSize", providers.gradleProperty("desktop.window.minSize"))
}
val appResources = tasks.register<Sync>("collectAppResources") {
    into(layout.buildDirectory.dir("app-resources"))
    into("desktop") {
        from(appProperties)
        brand["desktopIcon"]?.let { icon -> from(icon) { rename { "window-icon.ico" } } }
    }
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.components.resources)
        }
        jvmMain {
            resources.srcDir(appResources)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            // Provides Dispatchers.Main on the JVM (viewModelScope); without it the desktop app crashes on start.
            implementation(libs.kotlinx.coroutines.swing)
            implementation(project(":composeApp"))
            implementation(project(":data"))
            implementation(libs.koin.core)
            implementation(libs.multiplatform.settings)
        }
        // The in-memory preferences of the :data tests.
        jvmTest { kotlin.srcDir(rootProject.file("data/src/preferencesTest/kotlin")) }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.multiplatform.settings.test)
            // EscapeKeyTest shows the navigation in a window of its own.
            implementation(libs.navigation.compose)
            implementation(project(":shared"))
            implementation(project(":theme"))
        }
    }
}

compose.resources {
    packageOfResClass = "org.structured_barebone.desktop.resources"
}

compose.desktop {
    application {
        mainClass = "org.structured_barebone.desktop.MainKt"

        // ProGuard stays off in the release build: it removed the Ktor service providers.
        buildTypes.release.proguard {
            isEnabled.set(false)
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = brand["desktopPackageName"] ?: rootProject.name
            packageVersion = desktopVersionName.get()
            brand["vendor"]?.let { vendor = it }
            windows {
                // Per-user install without a directory page, and a Start menu entry.
                perUserInstall = true
                dirChooser = false
                shortcut = true
                menu = true
                desktopUpgradeUuid?.let { upgradeUuid = it }
                brand["desktopIcon"]?.let { iconFile.set(File(it)) }
            }
        }
    }
}

// Tells the app that it was started from Gradle for development (AppProperties.config). A packaged app is started by its
// own launcher and never gets this, so it cannot have the sample accounts.
tasks.withType<JavaExec>().configureEach {
    if ("Release" !in name) systemProperty("app.debugBuild", "true")
}

// The upgrade code ties every release of a product together; an installer without one of its own
// would replace or conflict with other products, so the MSI build refuses to run without it.
val hasUpgradeUuid = desktopUpgradeUuid != null
tasks.matching { it.name.startsWith("package") && it.name.endsWith("Msi") }.configureEach {
    val upgradeUuidPresent = hasUpgradeUuid
    doFirst {
        check(upgradeUuidPresent) {
            "MSI packaging needs desktop.upgradeUuid in gradle.properties or, for a brand with an id of its own, the brand key upgradeUuid (see gradle/brand.properties.example)."
        }
    }
}
