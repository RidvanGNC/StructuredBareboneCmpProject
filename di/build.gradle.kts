plugins {
    id("kmp-library")
}

kotlin {
    android {
        namespace = "org.structured_barebone.di"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.koin.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.multiplatform.settings)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.ktor.client.core)
            implementation(project(":data"))
            implementation(project(":feature"))
            implementation(project(":shared"))
            implementation(project(":viewmodel"))
        }
    }
}
