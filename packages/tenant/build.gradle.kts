plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {
    android {
        namespace = "org.structured_barebone.packages.tenant"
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
            implementation(libs.koin.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.multiplatform.settings)
            // tenantFeature is an AppFeature.
            api(project(":navigation"))
            implementation(project(":data"))
            implementation(project(":feature"))
            implementation(project(":shared"))
            implementation(project(":theme"))
            implementation(project(":ui"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.multiplatform.settings.test)
        }
        jvmTest {
            // The reader of the contract files, shared with :data.
            kotlin.srcDir(rootProject.file("data/src/contractTest/kotlin"))
            // The helpers of the tests that show the app, shared with :composeApp.
            kotlin.srcDir(rootProject.file("composeApp/src/appTest/kotlin"))
            kotlin.srcDir("src/appTest/kotlin")
            dependencies {
                // The acceptance tests run the package in the real app shell.
                implementation(project(":composeApp"))
                implementation(compose.desktop.currentOs)
                implementation(libs.compose.uiTest)
                implementation(libs.androidx.lifecycle.viewmodelCompose)
                implementation(libs.ktor.client.mock)
            }
        }
    }
}

// TenantContractTest reads them, so a changed contract must run the test again.
tasks.named<Test>("jvmTest") {
    listOf("tenant-api.openapi.yaml", "common.openapi.yaml", "backend/v1.json").forEach {
        inputs.file(rootProject.file("contracts/$it")).withPathSensitivity(PathSensitivity.RELATIVE)
    }
}

compose.resources {
    packageOfResClass = "org.structured_barebone.packages.tenant.resources"
}
