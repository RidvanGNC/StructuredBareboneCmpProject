package org.structured_barebone.packages.device.di

import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.SessionMethod
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.login.SignInContent
import org.structured_barebone.packages.device.DeviceOptions
import org.structured_barebone.packages.device.data.DeviceRepository
import org.structured_barebone.packages.device.data.DeviceSessionMethod
import org.structured_barebone.packages.device.defaultDeviceName
import org.structured_barebone.packages.device.session.DeviceTexts
import org.structured_barebone.packages.device.ui.DeviceSignIn
import org.structured_barebone.packages.device.viewmodel.DevicesViewModel
import org.structured_barebone.packages.device.viewmodel.PairingViewModel

internal fun deviceModule(options: DeviceOptions): Module = module {
    single<SessionMethod> { DeviceSessionMethod(get()) }
    single { DeviceRepository(get(), get(), get(), get(), options.permissions) }
    // Without a backend the sample accounts sign in, see DeviceSignIn.
    single<UserRepository> { if (get<AppConfig>().hasBackend) get<DeviceRepository>() else get<AuthRepository>() }
    single { SignInContent { DeviceSignIn(options) } }
    single(named("device")) { DeviceTexts.table }
    factory { PairingViewModel(defaultDeviceName(), get()) }
    factory { DevicesViewModel(get(), get()) }
}
