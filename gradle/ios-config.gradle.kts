// Writes iosApp/Configuration/Generated.xcconfig, so the iOS app gets its name, id, version and backend address
// from the same settings as Android and desktop. Xcode reads the file before it builds: run the task first, and
// again after a change (see iosApp/README.md). A product without iOS can delete this file, its line in the root
// build.gradle.kts and iosApp.
@Suppress("UNCHECKED_CAST")
val brand = rootProject.extra["brandValues"] as Map<String, String>

fun setting(environmentVariable: String, gradleProperty: String): Provider<String> =
    providers.environmentVariable(environmentVariable).filter { it.isNotEmpty() }.orElse(providers.gradleProperty(gradleProperty))

tasks.register("generateIosConfig") {
    group = "build setup"
    description = "Writes the Xcode settings of the iOS app from the app and brand settings."

    val settings = mapOf(
        "APP_DISPLAY_NAME" to (brand["productName"] ?: providers.gradleProperty("app.name").get()),
        // Apple allows letters, digits, '-' and '.' only.
        "PRODUCT_BUNDLE_IDENTIFIER" to (brand["applicationId"] ?: providers.gradleProperty("app.id").get()).replace('_', '-'),
        // Apple accepts numbers only.
        "MARKETING_VERSION" to setting("APP_VERSION_NAME", "app.version.name").get().substringBefore("-"),
        "CURRENT_PROJECT_VERSION" to providers.environmentVariable("APP_VERSION_CODE")
            .orElse(setting("GITHUB_RUN_NUMBER", "app.version.code")).get(),
        "APP_API_BASE_URL" to setting("APP_API_BASE_URL", "apiBaseUrl").getOrElse(""),
        "APP_UPDATE_URL" to setting("APP_UPDATE_URL", "updateUrl").getOrElse(""),
        "APP_ACCOUNT_MODE" to rootProject.extra["accountMode"].toString(),
        "APP_OFFLINE_NOTICE" to rootProject.extra["offlineNotice"].toString(),
        "APP_LINK_HOST" to rootProject.extra["linkHost"].toString(),
        "APP_LINK_SCHEME" to rootProject.extra["linkScheme"].toString(),
        // Only a team whose app id has the capability "Associated Domains" can sign with it.
        "CODE_SIGN_ENTITLEMENTS" to if (rootProject.extra["linkHost"] == "") "" else "Configuration/Links.entitlements",
        "APP_DEFAULT_LANGUAGE" to rootProject.extra["defaultLanguage"].toString(),
    )
    val file = rootProject.file("iosApp/Configuration/Generated.xcconfig")
    inputs.property("settings", settings)
    outputs.file(file)
    doLast {
        // "//" starts a comment in an xcconfig file; the empty $() between the slashes prevents that.
        val lines = settings.map { (key, value) -> "$key = ${value.replace("//", "/$()/")}" }
        file.writeText("// Written by `gradlew generateIosConfig`; do not edit.\n" + lines.joinToString("\n", postfix = "\n"))
    }
}
