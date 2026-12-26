@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("kmp-library")
}

kotlin {
    // javaMain: what desktop and Android have in common, the java.text formatters.
    applyDefaultHierarchyTemplate {
        common {
            group("java") {
                withCompilations { it.target.platformType in setOf(KotlinPlatformType.jvm, KotlinPlatformType.androidJvm) }
            }
        }
    }

    android {
        namespace = "org.structured_barebone.shared"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
