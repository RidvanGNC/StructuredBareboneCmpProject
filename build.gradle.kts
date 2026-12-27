import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

plugins {
    // setup:if android
    alias(libs.plugins.androidApplication) apply false
    // setup:end
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinx.serialization) apply false
}

// Optional branding (see AGENTS.md): without gradle/brand.gradle.kts the modules fall back to their defaults.
extra["brandValues"] = emptyMap<String, String>()
rootProject.file("gradle/brand.gradle.kts").takeIf { it.isFile }?.let { apply(from = it) }

// Whether the app has user accounts (see "Data source and accounts" in docs/architecture-decisions.md). Empty: required
// with a backend, none without one. Every host passes it on; it is checked here, so a typo fails the build, not the app.
// An empty variable counts as not set: that is what a workflow passes for a repository variable nobody defined.
extra["accountMode"] = providers.environmentVariable("APP_ACCOUNT_MODE").filter { it.isNotEmpty() }
    .orElse(providers.gradleProperty("accountMode")).getOrElse("")
    .also { require(it in setOf("", "none", "optional", "required")) { "accountMode must be none, optional or required: '$it'" } }

// Whether the app shows a line while the server cannot be reached; passed on and checked in the same way.
extra["offlineNotice"] = providers.environmentVariable("APP_OFFLINE_NOTICE").filter { it.isNotEmpty() }
    .orElse(providers.gradleProperty("offlineNotice")).getOrElse("").ifEmpty { "false" }
    .also { require(it in setOf("true", "false")) { "offlineNotice must be true or false: '$it'" } }

// The links that open pages of the app ("Links" in navigation/README.md): a host for https links, a scheme of the app's own,
// or both. Without them the app takes no links. Every product needs its own, so the brand file can name them too.
fun linkSetting(name: String, environmentVariable: String, form: String): String {
    @Suppress("UNCHECKED_CAST")
    val value = (extra["brandValues"] as Map<String, String>)[name]
        ?: providers.environmentVariable(environmentVariable).filter { it.isNotEmpty() }.orElse(providers.gradleProperty(name)).getOrElse("")
    require(value.isEmpty() || Regex(form).matches(value)) { "$name does not have the form $form: '$value'" }
    return value
}
extra["linkHost"] = linkSetting("linkHost", "APP_LINK_HOST", "[a-z0-9-]+(\\.[a-z0-9-]+)+")
extra["linkScheme"] = linkSetting("linkScheme", "APP_LINK_SCHEME", "(?!https?$)[a-z][a-z0-9+.-]*")
// Android only: the paths of the host that belong to the app, as the beginnings of paths separated by commas; empty for all.
extra["linkPaths"] = linkSetting("linkPaths", "APP_LINK_PATHS", "/[A-Za-z0-9._/-]*(,/[A-Za-z0-9._/-]*)*")

// The language until the user picks one: empty follows the device, otherwise one of the languages the app has.
extra["defaultLanguage"] = providers.environmentVariable("APP_DEFAULT_LANGUAGE").filter { it.isNotEmpty() }
    .orElse(providers.gradleProperty("defaultLanguage")).getOrElse("")
    .also { tag ->
        val translations = file("composeApp/src/commonMain/composeResources").list().orEmpty()
            .filter { it.startsWith("values-") }.map { it.removePrefix("values-") }
        val languages = listOf("en") + translations.sorted()
        require(tag.isEmpty() || tag in languages) { "defaultLanguage must be empty or one of $languages: '$tag'" }
    }

// Store or download page the "update required" screen opens. Empty: the screen has no button.
extra["updateUrl"] = providers.environmentVariable("APP_UPDATE_URL").filter { it.isNotEmpty() }
    .orElse(providers.gradleProperty("updateUrl")).getOrElse("")
    .also { require(it.isEmpty() || it.startsWith("https://")) { "updateUrl must be an https address: '$it'" } }

// setup:if ios
apply(from = "gradle/ios-config.gradle.kts")

// setup:end
subprojects {
    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        extensions.configure<ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose-stability.conf"))
            if (providers.gradleProperty("composeMetrics").isPresent) {
                val metricsDirectory = layout.buildDirectory.dir("compose-metrics")
                metricsDestination.set(metricsDirectory)
                reportsDestination.set(metricsDirectory)
            }
        }
    }
}
