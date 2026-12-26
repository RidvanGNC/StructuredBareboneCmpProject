plugins {
    id("kmp-library")
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {
    android {
        namespace = "org.structured_barebone.packages.tenant"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
            implementation(libs.ktor.client.core)
            implementation(project(":data"))
            implementation(project(":feature"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
