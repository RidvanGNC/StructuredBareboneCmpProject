plugins {
    id("kmp-library")
}

kotlin {
    android {
        namespace = "org.structured_barebone.shared"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
