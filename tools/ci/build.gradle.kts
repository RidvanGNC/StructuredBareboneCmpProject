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
    // setup:if maintenance
    // JsonElement API only, so the serialization compiler plugin is not needed.
    implementation(libs.kotlinx.serialization.json)
    // setup:end
    testImplementation(libs.kotlin.testJunit)
}

// BuildRulesTest reads these files; as inputs, a change to one of them runs the tests again.
tasks.test {
    inputs.files(
        rootProject.file(".github/workflows/ci.yml"),
        rootProject.file(".github/workflows/release.yml"),
        rootProject.file("build.gradle.kts"),
        rootProject.file("settings.gradle.kts"),
        rootProject.subprojects.map { it.file("build.gradle.kts") },
    ).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("repositoryBuildFiles")
}

application {
    mainClass.set("org.structured_barebone.tools.ci.MainKt")
}

tasks.named<JavaExec>("run") {
    // Commands work on the repository, not on this module's folder.
    workingDir = rootProject.layout.projectDirectory.asFile
    standardInput = System.`in`
}
