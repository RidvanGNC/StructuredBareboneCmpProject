plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {
    android {
        namespace = "org.structured_barebone.app"
        androidResources { enable = true }
    }

    listOf(
        iosArm64(), iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.navigation.compose)
            //Project
            // Part of the signature of startApp, which the hosts call.
            api(project(path = ":navigation"))
            implementation(project(path = ":screen:profile"))
            implementation(project(path = ":di"))
            implementation(project(path = ":data"))
            implementation(project(path = ":feature"))
            implementation(project(path = ":shared"))
            implementation(project(path = ":theme"))
            implementation(project(path = ":ui"))
            implementation(project(path = ":viewmodel"))
            implementation(project(path = ":screen:login"))
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            // The installed features, see InstalledFeatures.kt.
            implementation(project(":packages:sample"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmTest {
            // What tests that show the app need, shared with the packages that run in it.
            kotlin.srcDir("src/appTest/kotlin")
            // setup:if tenant
            // The server of InstalledPackagesTest.
            kotlin.srcDir(rootProject.file("packages/tenant/src/appTest/kotlin"))
            // setup:end
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.compose.uiTest)
                implementation(libs.multiplatform.settings)
                implementation(libs.multiplatform.settings.test)
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.ktor.client.mock)
                implementation(libs.navigation.event.compose)
                implementation(project(":viewmodel"))
                // Optional: only the tests install them. A product adds them to commonMain, see their README.
                implementation(project(":packages:account"))
                implementation(project(":packages:device"))
                implementation(project(":packages:images"))
                implementation(project(":packages:tenant"))
            }
        }
    }
}

// Rule tests read these files; without this a change in them alone would not run the tests again.
tasks.named<Test>("jvmTest") {
    inputs.files(rootProject.fileTree("iosApp") { include("**/*.swift", "**/Info.plist", "Configuration/Config.xcconfig") })
    inputs.files(rootProject.fileTree("androidApp/src/main") { include("AndroidManifest.xml", "res/xml/*.xml") })
    inputs.files(rootProject.fileTree("androidApp/src/main/kotlin"), rootProject.fileTree("desktopApp/src/jvmMain/kotlin"))
    inputs.files(rootProject.file("settings.gradle.kts"), rootProject.subprojects.map { it.buildFile })
}

compose.resources {
    packageOfResClass = "org.structured_barebone.cmp_project.resources"
}
