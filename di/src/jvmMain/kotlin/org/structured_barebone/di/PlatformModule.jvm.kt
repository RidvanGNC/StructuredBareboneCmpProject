package org.structured_barebone.di

import com.russhwolf.settings.Settings
import org.koin.dsl.module
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.DesktopStorage

/** The host must register its `DesktopIdentity`: without one there is no name under which data could be kept. */
actual val platformModule = module {
    single { DesktopStorage(identity = get()) }
    single<Settings> { get<DesktopStorage>().settings }
    single<SecureKeyStore> { get<DesktopStorage>().secureKeyStore }
}
