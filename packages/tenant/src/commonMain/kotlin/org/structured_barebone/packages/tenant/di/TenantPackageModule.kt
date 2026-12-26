package org.structured_barebone.packages.tenant.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.onClose
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.SessionHeader
import org.structured_barebone.feature.AllFeaturesVisible
import org.structured_barebone.feature.FeatureVisibilityPolicy
import org.structured_barebone.navigation.AppGate
import org.structured_barebone.packages.tenant.catalog.EntitlementVisibilityPolicy
import org.structured_barebone.packages.tenant.data.KtorTenantRepository
import org.structured_barebone.packages.tenant.data.TenantRepository
import org.structured_barebone.packages.tenant.resources.Res
import org.structured_barebone.packages.tenant.resources.tenant_membership_lost
import org.structured_barebone.packages.tenant.runtime.TenantHeader
import org.structured_barebone.packages.tenant.runtime.TenantSessionStore
import org.structured_barebone.packages.tenant.ui.TenantGate
import org.structured_barebone.ui.MessageTexts

/** Part of `tenantFeature`; without a backend or accounts there are no tenants and the package changes nothing. */
internal val tenantPackageModule: Module = module {
    single { TenantHeader() }
    single<SessionHeader>(named("tenant")) { get<TenantHeader>() }
    single<TenantRepository> { KtorTenantRepository(get(), get()) }
    single {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        TenantSessionStore(get(), get(), get(), get(), get(), scope)
    } onClose { it?.close() }
    single {
        val store = get<TenantSessionStore>()
        val hasTenants = get<AppConfig>().hasTenants
        AppGate(store.activeTenantId) { scope, pages -> if (hasTenants) TenantGate(store, scope, pages) else pages() }
    }
    // Replaces the base policy that shows every compiled feature.
    single<FeatureVisibilityPolicy> {
        if (get<AppConfig>().hasTenants) EntitlementVisibilityPolicy(get<TenantSessionStore>().state) else AllFeaturesVisible
    }
    single(named("tenant")) { MessageTexts(mapOf(TenantSessionStore.MEMBERSHIP_LOST to Res.string.tenant_membership_lost)) }
}

private val AppConfig.hasTenants: Boolean get() = hasBackend && authEnabled
