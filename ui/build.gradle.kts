plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "org.structured_barebone.ui"
        androidResources { enable = true }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.koin.compose)
            implementation(project(":feature"))
            implementation(project(":shared"))
            implementation(project(":theme"))
        }
    }
}

compose.resources {
    packageOfResClass = "org.structured_barebone.ui.resources"
    // Screens in other modules use the shared texts (language names, common actions).
    publicResClass = true
}
