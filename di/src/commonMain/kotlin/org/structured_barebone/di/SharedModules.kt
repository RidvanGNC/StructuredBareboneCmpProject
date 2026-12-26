package org.structured_barebone.di

import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module
import org.koin.dsl.onClose
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.AppLog
import org.structured_barebone.data.client.ConnectivityMonitor
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.GuestAccess
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.RevokeSessionStep
import org.structured_barebone.data.client.SessionCleaner
import org.structured_barebone.data.client.SessionHooks
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.SessionMethod
import org.structured_barebone.data.client.SignOutStep
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.TokenStorage
import org.structured_barebone.data.client.UpdateGate
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.AppearanceRepository
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.domain.GuestAccessRepository
import org.structured_barebone.data.domain.LanguageRepository
import org.structured_barebone.data.domain.TemplateRepository
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.data.implementation.AppearanceRepositoryImpl
import org.structured_barebone.data.implementation.AuthRepositoryImpl
import org.structured_barebone.data.implementation.GuestAccessRepositoryImpl
import org.structured_barebone.data.implementation.LanguageRepositoryImpl
import org.structured_barebone.data.implementation.SampleAccounts
import org.structured_barebone.data.implementation.SampleAuthRepository
import org.structured_barebone.data.implementation.SampleGuestAccess
import org.structured_barebone.data.implementation.TemplateRepositoryImpl
import org.structured_barebone.feature.AccountPermissions
import org.structured_barebone.feature.AllFeaturesVisible
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.feature.FeatureRegistry
import org.structured_barebone.feature.FeatureVisibilityPolicy
import org.structured_barebone.feature.UserPermissions
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.viewmodel.AppearanceViewModel
import org.structured_barebone.viewmodel.LanguageViewModel
import org.structured_barebone.viewmodel.LoginViewModel
import org.structured_barebone.viewmodel.ProfileViewModel
import org.structured_barebone.viewmodel.SampleRecordViewModel
import org.structured_barebone.viewmodel.SessionViewModel
import org.structured_barebone.viewmodel.TemplateViewModel

/**
 * Starts Koin with the base module. [config] carries the deployment settings of the host and [features] the
 * feature modules compiled into the app; their Koin modules are loaded too. Modules the host adds in
 * [appDeclaration] are loaded last, so they can replace definitions, for example the [FeatureVisibilityPolicy].
 */
fun initKoin(
    config: AppConfig = AppConfig(),
    features: List<FeatureModule> = emptyList(),
    appDeclaration: KoinAppDeclaration = {},
) {
    startKoin {
        modules(commonModule(config, features))
        modules(features.flatMap { it.koinModules })
        appDeclaration()
    }
}

fun commonModule(config: AppConfig = AppConfig(), features: List<FeatureModule> = emptyList()) = module {
    val hasServerSessions = config.hasBackend && config.authEnabled
    includes(platformModule)
    single { config }
    single { UpdateGate() }
    single { AppMessages() }
    single { FeatureRegistry(features, getOrNull<FeatureVisibilityPolicy>() ?: AllFeaturesVisible) }
    single { FeatureAccess(get(), getOrNull(), get()) }
    // Only a real session is stored; sample accounts and an app without accounts never touch a stored one.
    single<TokenProvider> { if (hasServerSessions) TokenStorage(get(), get()) else InMemoryTokenProvider() }
    single<SessionMethod> { AccountSessionMethod(config) }
    single<HttpClient> {
        createHttpClient(
            HttpClientOptions(
                tokenProvider = get<TokenProvider>().takeIf { hasServerSessions },
                apiBaseUrl = config.apiBaseUrl.takeIf { config.hasBackend },
                sessionMethod = get(),
                updateGate = get(),
                enableNetworkLogging = AppLog.debug,
                sessionHeaders = getAll(),
            ),
        )
    }
    if (config.hasBackend) single { ConnectivityMonitor(get(), config.healthUrl) }
    // Koin replaces a definition of the same type and name, so every step needs its own name.
    if (hasServerSessions) factory<SignOutStep>(named("revoke-session")) { RevokeSessionStep(get(), get(), get()) }
    single { SessionCleaner(get(), getAll<SignOutStep>()) }
    single { CurrentUser(get(), get(), processScope()) } onClose { it?.close() }
    single<UserPermissions> { AccountPermissions(get(), get()) }
    single<GuestAccessRepository> { if (config.usesSampleAccounts) SampleGuestAccess() else GuestAccessRepositoryImpl(get(), get()) }
    single { GuestAccess(get(), get(), get(), getOrNull()) }
    single {
        SessionManager(get(), get(), get(), get(), get<FeatureRegistry>().asSessionHooks(), get(), processScope(), get())
    } onClose { it?.close() }
    single { SampleAccounts() }
    single<AuthRepository> {
        if (config.usesSampleAccounts) SampleAuthRepository(get(), get()) else AuthRepositoryImpl(get(), get(), get())
    }
    single<UserRepository> { get<AuthRepository>() }
    single<TemplateRepository> {
        val guests = get<GuestAccess>()
        TemplateRepositoryImpl(guestLimit = { guests.preview(SampleGuestAccess.SAMPLE_RECORDS)?.maxRecords })
    }
    single<LanguageRepository> { LanguageRepositoryImpl(get()) }
    single<AppearanceRepository> { AppearanceRepositoryImpl(get()) }
    factory { TemplateViewModel(get(), get()) }
    factory { (id: Int) -> SampleRecordViewModel(id, get()) }
    factory { LanguageViewModel(get()) }
    factory { AppearanceViewModel(get()) }
    factory { LoginViewModel(get(), if (config.usesSampleAccounts) get<SampleAccounts>().all else emptyList()) }
    factory { ProfileViewModel(get(), get(), get()) }
    factory { SessionViewModel(get()) }
}

private fun processScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

private fun FeatureRegistry.asSessionHooks() = object : SessionHooks {
    override suspend fun startup() = start()
    override suspend fun signedIn() = this@asSessionHooks.signedIn()
    override suspend fun sessionEnded() = this@asSessionHooks.sessionEnded()
}
