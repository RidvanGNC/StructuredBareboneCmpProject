package org.structured_barebone.packages.tenant

import org.koin.mp.KoinPlatform
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.SlotContent
import org.structured_barebone.packages.tenant.di.tenantPackageModule
import org.structured_barebone.packages.tenant.runtime.TenantSessionStore
import org.structured_barebone.packages.tenant.ui.TenantSwitcher

/** The whole package in one value; a tenant-aware product adds it to `installedFeatures`. */
val tenantFeature = AppFeature(
    module = FeatureModule(
        id = "tenant",
        version = "1.0.0",
        koinModules = listOf(tenantPackageModule),
        onSessionEnded = { KoinPlatform.getKoin().get<TenantSessionStore>().clear() },
    ),
    slots = listOf(SlotContent(AppSlot.TOP_BAR, order = 100) { TenantSwitcher() }),
)
