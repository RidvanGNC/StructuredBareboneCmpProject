package org.structured_barebone.cmp_project

import org.koin.core.qualifier.named
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.SignOutStep
import org.structured_barebone.di.initKoin
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.AppLinks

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
    modules(
        module {
            single { features }
            single { AppLinks(features, config, get()) }
            // Whoever signs in next must not get a link that was meant for the user who is leaving.
            single<SignOutStep>(named("forget-link")) { SignOutStep { get<AppLinks>().forget() } }
        },
    )
    appDeclaration()
}

/**
 * Hands a link over that the system opened the app with, for example `https://app.example.invalid/notes/7`. The host calls
 * it after [startApp], whether or not [App] is shown yet. It does nothing in a build without a link address.
 */
fun openLink(link: String) = KoinPlatform.getKoin().get<AppLinks>().open(link)
