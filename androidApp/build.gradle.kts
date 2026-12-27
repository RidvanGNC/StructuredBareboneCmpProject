import com.android.build.api.artifact.SingleArtifact
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

val appVersionName = providers.environmentVariable("APP_VERSION_NAME")
    .orElse(providers.gradleProperty("app.version.name"))
val appVersionCode = providers.environmentVariable("APP_VERSION_CODE")
    .orElse(providers.environmentVariable("GITHUB_RUN_NUMBER"))
    .orElse(providers.gradleProperty("app.version.code"))
    .map(String::toInt)

// Optional branding from gradle/brand.gradle.kts; empty when that file was removed.
@Suppress("UNCHECKED_CAST")
val brand = rootProject.extra["brandValues"] as Map<String, String>

// Backend root URL. Without it the app runs on fixture data.
val apiBaseUrl = providers.environmentVariable("APP_API_BASE_URL").filter { it.isNotEmpty() }
    .orElse(providers.gradleProperty("apiBaseUrl"))
    .orElse("")

// Store or download page the "update required" screen opens; https only. Without it the screen has no button.
val updateUrl = providers.environmentVariable("APP_UPDATE_URL").filter { it.isNotEmpty() }
    .orElse(providers.gradleProperty("updateUrl"))
    .orElse("")

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

android {
    namespace = "org.structured_barebone.cmp_project"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = brand["applicationId"] ?: providers.gradleProperty("app.id").get()
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = appVersionCode.get()
        versionName = appVersionName.get()
        manifestPlaceholders["appLabel"] = brand["productName"] ?: providers.gradleProperty("app.name").get()
        buildConfigField("String", "API_BASE_URL", "\"${apiBaseUrl.get()}\"")
        buildConfigField("String", "UPDATE_URL", "\"${updateUrl.get()}\"")
        buildConfigField("String", "ACCOUNT_MODE", "\"${rootProject.extra["accountMode"]}\"")
        buildConfigField("boolean", "OFFLINE_NOTICE", rootProject.extra["offlineNotice"].toString())
        buildConfigField("String", "LINK_HOST", "\"${rootProject.extra["linkHost"]}\"")
        buildConfigField("String", "LINK_SCHEME", "\"${rootProject.extra["linkScheme"]}\"")
        buildConfigField("String", "DEFAULT_LANGUAGE", "\"${rootProject.extra["defaultLanguage"]}\"")
    }
    buildFeatures {
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // Prebuilt library from Compose; where the NDK strip tool is missing (CI runners) AGP warns that it
            // cannot strip it and packages it unchanged, which is what this setting does without the warning.
            keepDebugSymbols += "**/libandroidx.graphics.path.so"
        }
    }
    // Release signing comes from the environment (CI secrets) or from -P properties; never from files in the
    // repository. Without a keystore the release build is produced unsigned.
    val keystoreFile = providers.environmentVariable("ANDROID_KEYSTORE_FILE")
        .orElse(providers.gradleProperty("android.keystore.file"))
    signingConfigs {
        if (keystoreFile.isPresent) {
            create("release") {
                storeFile = file(keystoreFile.get())
                storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD")
                    .orElse(providers.gradleProperty("android.keystore.password")).get()
                keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS")
                    .orElse(providers.gradleProperty("android.key.alias")).get()
                keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD")
                    .orElse(providers.gradleProperty("android.key.password")).get()
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    // A product's launcher icons (brand key androidIconDir) replace the template ones.
    brand["androidIconDir"]?.let { iconDir ->
        sourceSets {
            getByName("debug").res.directories.add(iconDir)
            getByName("release").res.directories.add(iconDir)
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

/** The part of the manifest that lets links open the app. */
abstract class WriteLinkManifest : DefaultTask() {
    @get:Input abstract val linkHost: Property<String>
    @get:Input abstract val linkScheme: Property<String>
    @get:Input abstract val linkPaths: Property<String>
    @get:OutputFile abstract val manifest: RegularFileProperty

    @TaskAction
    fun write() {
        val paths = linkPaths.get().split(',').filter { it.isNotEmpty() }.joinToString("") { """<data android:pathPrefix="$it" />""" }
        val https = """<data android:scheme="https" /><data android:host="${linkHost.get()}" />$paths"""
        val filters = listOfNotNull(
            filter(""" android:autoVerify="true"""", https).takeIf { linkHost.get().isNotEmpty() },
            filter("", """<data android:scheme="${linkScheme.get()}" />""").takeIf { linkScheme.get().isNotEmpty() },
        )
        // singleTask: a link reaches the open app instead of starting a second one inside the app that shows the link.
        manifest.get().asFile.writeText(
            """
            |<manifest xmlns:android="http://schemas.android.com/apk/res/android">
            |    <application>
            |        <activity android:name="org.structured_barebone.cmp_project.MainActivity" android:exported="true" android:launchMode="singleTask">
            |            ${filters.joinToString("\n            ")}
            |        </activity>
            |    </application>
            |</manifest>
            |""".trimMargin(),
        )
    }

    private fun filter(attributes: String, data: String) = "<intent-filter$attributes>" +
        """<action android:name="android.intent.action.VIEW" />""" +
        """<category android:name="android.intent.category.DEFAULT" /><category android:name="android.intent.category.BROWSABLE" />""" +
        "$data</intent-filter>"
}

val linkSettings = listOf("linkHost", "linkScheme", "linkPaths").associateWith { rootProject.extra[it].toString() }
if (linkSettings.getValue("linkHost").isNotEmpty() || linkSettings.getValue("linkScheme").isNotEmpty()) {
    val writeLinkManifest = tasks.register<WriteLinkManifest>("writeLinkManifest") {
        linkHost = linkSettings.getValue("linkHost")
        linkScheme = linkSettings.getValue("linkScheme")
        linkPaths = linkSettings.getValue("linkPaths")
    }
    androidComponents.onVariants { it.sources.manifests.addGeneratedManifestFile(writeLinkManifest, WriteLinkManifest::manifest) }
}

// Plain http is for debug builds only (src/debug). The merged manifest is checked, so a library or a later edit
// cannot open it for a release unnoticed. A release network security config would override the attribute.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
        val httpCheck = tasks.register("checkReleaseRejectsHttp") {
            group = "verification"
            description = "Fails when the release manifest allows unencrypted http."
            inputs.file(manifest)
            doLast {
                val application = Regex("<application[^>]*>").find(manifest.get().asFile.readText())?.value.orEmpty()
                check("android:usesCleartextTraffic=\"false\"" in application && "android:networkSecurityConfig" !in application) {
                    "The release manifest must set usesCleartextTraffic=\"false\" and no networkSecurityConfig: $application"
                }
            }
        }
        tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" || it.name == "check" }
            .configureEach { dependsOn(httpCheck) }
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation(project(":data"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.koin.android)
    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}
