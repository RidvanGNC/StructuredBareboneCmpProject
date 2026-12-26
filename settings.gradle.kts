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
include(":androidApp")
include(":desktopApp")
include(":shared")
include(":navigation")
include(":viewmodel")
include(":di")
include(":theme")
include(":ui")
include(":feature")

// Optional product capabilities. Apps opt in explicitly; the base template has no tenancy dependency.
include(":packages:tenant")
include(":packages:account")
include(":packages:images")

// Developer tooling (not shipped): local CI and the weekly maintenance (tools/ci/README.md).
include(":tools:ci")

//Screens
include(":data")
include(":screen:template")
include(":screen:login")
include(":screen:profile")
