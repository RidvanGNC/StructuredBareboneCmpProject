plugins {
    id("kmp-library")
}

kotlin {
    android {
        namespace = "org.structured_barebone.viewmodel"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.kotlinx.coroutines.core)
            implementation(project(":shared"))
            implementation(project(":data"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
