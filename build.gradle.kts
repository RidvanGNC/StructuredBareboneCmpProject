import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

plugins {
    alias(libs.plugins.androidApplication) apply false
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
extra["accountMode"] = providers.environmentVariable("APP_ACCOUNT_MODE")
    .orElse(providers.gradleProperty("accountMode")).getOrElse("")
    .also { require(it in setOf("", "none", "optional", "required")) { "accountMode must be none, optional or required: '$it'" } }

// Whether the app shows a line while the server cannot be reached; passed on and checked in the same way.
extra["offlineNotice"] = providers.environmentVariable("APP_OFFLINE_NOTICE")
    .orElse(providers.gradleProperty("offlineNotice")).getOrElse("").ifEmpty { "false" }
    .also { require(it in setOf("true", "false")) { "offlineNotice must be true or false: '$it'" } }

// The links that open pages of the app ("Links" in navigation/README.md): a host for https links, a scheme of the app's own,
// or both. Without them the app takes no links. Every product needs its own, so the brand file can name them too.
fun linkSetting(name: String, environmentVariable: String, form: String): String {
    @Suppress("UNCHECKED_CAST")
    val value = (extra["brandValues"] as Map<String, String>)[name]
        ?: providers.environmentVariable(environmentVariable).orElse(providers.gradleProperty(name)).getOrElse("")
    require(value.isEmpty() || Regex(form).matches(value)) { "$name does not have the form $form: '$value'" }
    return value
}
extra["linkHost"] = linkSetting("linkHost", "APP_LINK_HOST", "[a-z0-9-]+(\\.[a-z0-9-]+)+")
extra["linkScheme"] = linkSetting("linkScheme", "APP_LINK_SCHEME", "(?!https?$)[a-z][a-z0-9+.-]*")
// Android only: the paths of the host that belong to the app, as the beginnings of paths separated by commas; empty for all.
extra["linkPaths"] = linkSetting("linkPaths", "APP_LINK_PATHS", "/[A-Za-z0-9._/-]*(,/[A-Za-z0-9._/-]*)*")

apply(from = "gradle/ios-config.gradle.kts")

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
