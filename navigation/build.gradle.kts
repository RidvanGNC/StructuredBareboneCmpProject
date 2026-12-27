plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {
    android {
        namespace = "org.structured_barebone.navigation"
        androidResources { enable = true }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.navigation.compose)
            // A feature module needs :navigation only: its AppFeature contains a FeatureModule and its routes are serializable.
            api(project(":feature"))
            api(libs.kotlinx.serialization.json)
            implementation(project(":data"))
            implementation(project(":shared"))
            implementation(project(":theme"))
            implementation(project(":ui"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

compose.resources {
    packageOfResClass = "org.structured_barebone.navigation.resources"
}
