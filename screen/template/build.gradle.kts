plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "org.structured_barebone.template"
        androidResources { enable = true }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.koin.compose.viewmodel)
            implementation(project(":viewmodel"))
            implementation(project(":data"))
            implementation(project(":shared"))
            implementation(project(":theme"))
            implementation(project(":ui"))
        }
    }
}

compose.resources {
    packageOfResClass = "org.structured_barebone.template.resources"
}
