package org.structured_barebone.cmp_project

import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.packages.sample.sampleFeature

/**
 * The features of the Android, desktop and iOS app. To add one, add its Gradle module to `composeApp/build.gradle.kts`
 * and its `AppFeature` to `features`. Base pages and menu entries are replaced or hidden here too, for example with
 * `base = baseFeature.withoutMenuEntry(Screen.Profile::class)`; see `navigation/README.md`.
 */
val installedFeatures = AppFeatures(
    base = baseFeature,
    features = listOf(
        sampleFeature,
    ),
)
