import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Developer tooling, never shipped: `./gradlew -q :tools:ci:run --args="local ..."` (tools/ci/README.md).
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
    // JsonElement API only, so the serialization compiler plugin is not needed.
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.kotlin.testJunit)
}

application {
    mainClass.set("org.structured_barebone.tools.ci.MainKt")
}

tasks.named<JavaExec>("run") {
    // Commands work on the repository, not on this module's folder.
    workingDir = rootProject.layout.projectDirectory.asFile
    standardInput = System.`in`
}
