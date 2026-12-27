plugins {
    id("kmp-library")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinx.serialization)
}

kotlin {
    android {
        namespace = "org.structured_barebone.packages.sample"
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
            implementation(libs.navigation.compose)
            // AppFeature is what the host gets from this package.
            api(project(":navigation"))
            implementation(project(":data"))
            implementation(project(":shared"))
            implementation(project(":theme"))
            implementation(project(":ui"))
            implementation(project(":viewmodel"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest {
            // SampleAppTest shows the samples in the real app shell.
            kotlin.srcDir(rootProject.file("composeApp/src/appTest/kotlin"))
            dependencies {
                implementation(project(":composeApp"))
                implementation(compose.desktop.currentOs)
                implementation(libs.compose.uiTest)
                implementation(libs.androidx.lifecycle.viewmodelCompose)
                implementation(libs.ktor.client.mock)
                implementation(libs.multiplatform.settings)
                implementation(libs.multiplatform.settings.test)
            }
        }
    }
}

compose.resources {
    packageOfResClass = "org.structured_barebone.packages.sample.resources"
}
