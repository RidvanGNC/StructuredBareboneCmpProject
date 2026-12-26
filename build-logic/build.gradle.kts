// Build settings the Kotlin Multiplatform modules share: src/main/kotlin/kmp-library.gradle.kts.
plugins {
    `kotlin-dsl`
}

dependencies {
    // The classes come from the root build's plugins block at run time; versions stay in the catalog.
    compileOnly(libs.plugins.kotlinMultiplatform.map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version}" })
    compileOnly(libs.plugins.androidKotlinMultiplatformLibrary.map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version}" })
}
