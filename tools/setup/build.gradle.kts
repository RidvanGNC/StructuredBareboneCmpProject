import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Developer tooling, never shipped: scripts/setup.cmd and scripts/setup.sh (tools/setup/README.md).
plugins {
    alias(libs.plugins.kotlinJvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    // setup:if template
    implementation(libs.jline.terminalJni)
    // setup:end
    testImplementation(libs.kotlin.testJunit)
}

// The tests work on the files of this repository, so a change to any of them runs the tests again.
tasks.test {
    inputs.files(
        fileTree("../..") {
            exclude("**/build", "**/.gradle", "**/.kotlin", "**/.git", "**/.idea", "**/xcuserdata")
            exclude("local.properties", "iosApp/Configuration/Generated.xcconfig")
        },
    ).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("repositoryFiles")
}

application {
    mainClass.set("org.structured_barebone.tools.setup.MainKt")
    // setup:if template
    // The menu reads single keys with a native library, which Java 24 and newer warn about otherwise.
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
    // setup:end
}
