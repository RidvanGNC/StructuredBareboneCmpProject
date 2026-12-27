import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

plugins {
    id("kmp-library")
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {
    android {
        namespace = "org.structured_barebone.data"
    }

    // The keychain refuses a program without entitlements. A simulator reads them from this section of the test binary.
    iosSimulatorArm64().binaries.getTest(NativeBuildType.DEBUG).linkerOpts(
        "-sectcreate", "__TEXT", "__entitlements", file("src/iosTest/keychain-test.entitlements").path,
    )

    sourceSets {
        androidMain.dependencies {
            implementation(libs.ktor.client.android)
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.multiplatform.settings)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.client.serialization)
            implementation(libs.ktor.serialization.kotlinx.json)
            // AppConfig names an AppLanguage.
            api(project(":shared"))
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.cio)
            implementation(libs.jna.platform)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.multiplatform.settings.test)
        }
        // Tests with real sockets: the same files run with the engine of the desktop and with the one of Android.
        jvmTest {
            kotlin.srcDir("src/engineTest/kotlin")
            // The reader of the contract files; packages with a contract of their own use it too.
            kotlin.srcDir("src/contractTest/kotlin")
            // Preferences that live only in the test; :desktopApp uses them too.
            kotlin.srcDir("src/preferencesTest/kotlin")
        }
        named("androidHostTest") { kotlin.srcDir("src/engineTest/kotlin") }
    }
}

// BackendContractTest reads it, so a new copy must run the test again.
tasks.named<Test>("jvmTest") {
    inputs.file(rootProject.file("contracts/backend/v1.json")).withPathSensitivity(PathSensitivity.RELATIVE)
}
