plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {
    android {
        namespace = "org.structured_barebone.packages.device"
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
            implementation(libs.navigation.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.ktor.client.core)
            // AppFeature is what the host gets from this package.
            api(project(":navigation"))
            implementation(project(":data"))
            implementation(project(":screen:login"))
            implementation(project(":shared"))
            implementation(project(":theme"))
            implementation(project(":ui"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        // The reader of the contract copy is the one of :data.
        jvmTest { kotlin.srcDir(rootProject.file("data/src/contractTest/kotlin")) }
    }
}

// DeviceContractTest reads it, so a new copy must run the test again.
tasks.named<Test>("jvmTest") {
    inputs.file(rootProject.file("contracts/backend/v1.devices.json")).withPathSensitivity(PathSensitivity.RELATIVE)
}

compose.resources {
    packageOfResClass = "org.structured_barebone.packages.device.resources"
}
