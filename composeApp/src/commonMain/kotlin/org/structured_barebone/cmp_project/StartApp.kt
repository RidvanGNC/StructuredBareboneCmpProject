package org.structured_barebone.cmp_project

import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.di.initKoin
import org.structured_barebone.navigation.AppFeatures

/**
 * Starts the shared code; every host calls it once before it shows [App]. The Koin modules and hooks of [features] are
 * registered here and [App] reads its pages from the same value, so neither can be forgotten.
 *
 * @param appDeclaration what only the host knows, for example the Android context or the desktop identity.
 */
fun startApp(
    config: AppConfig,
    features: AppFeatures = installedFeatures,
    appDeclaration: KoinAppDeclaration = {},
) = initKoin(config, features.modules) {
    modules(module { single { features } })
    appDeclaration()
}
