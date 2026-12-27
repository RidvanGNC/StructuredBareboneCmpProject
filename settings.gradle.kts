rootProject.name = "StructuredBareboneCmpProject"

pluginManagement {
    // Shared module settings (the kmp-library plugin).
    includeBuild("build-logic")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":composeApp")
// setup:if android
include(":androidApp")
// setup:end
// setup:if desktop
include(":desktopApp")
// setup:end
include(":shared")
include(":navigation")
include(":viewmodel")
include(":di")
include(":theme")
include(":ui")
include(":feature")

// Packages that a product adds or removes: scripts/setup.* module add <name>. The app contains those that composeApp names
// in its build file and in InstalledFeatures.kt; the base modules depend on none of them.
include(":packages:sample")
include(":packages:tenant")
include(":packages:account")
include(":packages:device")
include(":packages:images")

// Developer tooling (not shipped): local CI and the weekly maintenance (tools/ci/README.md), scripts/setup.* (tools/setup/README.md).
include(":tools:ci")
include(":tools:setup")

//Screens
include(":data")
include(":screen:login")
include(":screen:profile")
