import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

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

// -PiosTestDevice=<udid> runs the simulator tests on that booted simulator. The default is a stand-alone process without
// the system services, and the keychain is one of them.
providers.gradleProperty("iosTestDevice").orNull?.let { bootedDevice ->
    tasks.withType<KotlinNativeSimulatorTest>().configureEach {
        device.set(bootedDevice)
        standalone.set(false)
    }
}
