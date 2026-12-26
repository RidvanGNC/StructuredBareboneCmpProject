plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "org.structured_barebone.packages.images"
        androidResources { enable = true }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.coil.compose.core)
            implementation(libs.coil.network.core)
            implementation(libs.koin.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.ktor.client.core)
            // Part of the type of imagesFeature.
            api(project(":navigation"))
            implementation(project(":data"))
            implementation(project(":theme"))
            implementation(project(":ui"))
        }
        // Desktop and iOS decode with Skia; the same files are compiled for both.
        jvmMain { kotlin.srcDir("src/skiaMain/kotlin") }
        iosMain { kotlin.srcDir("src/skiaMain/kotlin") }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        jvmTest.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.compose.uiTest)
            implementation(project(":shared"))
        }
    }
}

compose.resources {
    packageOfResClass = "org.structured_barebone.packages.images.resources"
}
