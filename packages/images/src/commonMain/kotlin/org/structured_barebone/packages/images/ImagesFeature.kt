package org.structured_barebone.packages.images

import org.koin.dsl.module
import org.koin.dsl.onClose
import org.koin.mp.KoinPlatform
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature

private val imagesModule = module {
    single { RemoteImages(imagePlatform(), get(), get(), get(), getAll()) } onClose { it?.close() }
}

/** Add it to `installedFeatures`; [RemoteImage] works in every screen then. */
val imagesFeature = AppFeature(
    module = FeatureModule(
        id = "images",
        version = "1.0.0",
        koinModules = listOf(imagesModule),
        onSessionEnded = { KoinPlatform.getKoin().get<RemoteImages>().clear() },
    ),
)
