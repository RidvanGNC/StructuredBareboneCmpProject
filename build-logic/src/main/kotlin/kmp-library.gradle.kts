import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * Settings of every shared module: targets (JVM, Android, iOS), Java level, Android SDK levels, and the common tests on
 * the Android target too. A module adds only its namespace, source set dependencies and what is special about it.
 */
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

val catalog = versionCatalogs.named("libs")
fun sdkLevel(name: String) = catalog.findVersion(name).get().requiredVersion.toInt()

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    android {
        compileSdk = sdkLevel("android-compileSdk")
        minSdk = sdkLevel("android-minSdk")
        withHostTest { }
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()
}
