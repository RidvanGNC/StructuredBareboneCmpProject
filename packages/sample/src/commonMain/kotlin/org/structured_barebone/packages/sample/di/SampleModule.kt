package org.structured_barebone.packages.sample.di

import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.structured_barebone.data.client.GuestAccess
import org.structured_barebone.data.model.GuestContent
import org.structured_barebone.data.model.GuestLevel
import org.structured_barebone.packages.sample.SAMPLE_RECORDS
import org.structured_barebone.packages.sample.data.SampleRepository
import org.structured_barebone.packages.sample.data.SampleRepositoryImpl
import org.structured_barebone.packages.sample.viewmodel.SampleRecordViewModel
import org.structured_barebone.packages.sample.viewmodel.WorkspaceViewModel

internal val sampleModule: Module = module {
    // What a guest sees without a backend; a real server decides it itself.
    single(named(SAMPLE_RECORDS)) { GuestContent(SAMPLE_RECORDS, GuestLevel.PREVIEW, maxRecords = 40) }
    single<SampleRepository> {
        val guests = get<GuestAccess>()
        SampleRepositoryImpl(guestLimit = { guests.preview(SAMPLE_RECORDS)?.maxRecords })
    }
    factory { WorkspaceViewModel(get(), get()) }
    factory { (id: Int) -> SampleRecordViewModel(id, get()) }
}
