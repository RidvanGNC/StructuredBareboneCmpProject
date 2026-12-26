// The tool is also a build of its own (scripts/setup.*), so it starts in seconds, without the Android SDK and even while the
// app does not build. The root build includes it as a module, which is why its tests run with all the others.
rootProject.name = "setup"

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
    versionCatalogs {
        create("libs") { from(files("../../gradle/libs.versions.toml")) }
    }
}
