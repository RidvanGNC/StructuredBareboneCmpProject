package org.structured_barebone.data.implementation

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.domain.GuestAccessRepository
import org.structured_barebone.data.model.GuestAccessResponse
import org.structured_barebone.data.model.GuestContent
import org.structured_barebone.data.model.GuestLevel
import org.structured_barebone.data.model.GuestSetting
import org.structured_barebone.shared.model.Result

/** `GET /guest-access`; see `contracts/common.openapi.yaml`. */
class GuestAccessRepositoryImpl(private val httpClient: HttpClient, private val config: AppConfig) :
    BaseRepository(), GuestAccessRepository {
    override suspend fun setting(): Result<GuestSetting> = safeCall {
        httpClient.get(config.url("/guest-access")).body<GuestAccessResponse>().toSetting()
    }
}

/**
 * The guest setting of an app with sample accounts, so that the guest state can be tried without a backend. Register
 * another one in Koin to open the content of a feature. Used only while `AppConfig.usesSampleAccounts` is true.
 */
class SampleGuestAccess(
    private val content: List<GuestContent> = listOf(GuestContent(SAMPLE_RECORDS, GuestLevel.PREVIEW, maxRecords = 40)),
) : GuestAccessRepository {
    override suspend fun setting(): Result<GuestSetting> = Result.Success(GuestSetting(enabled = true, content))

    companion object {
        /** The key of the fixture records of the template screen. */
        const val SAMPLE_RECORDS = "sample.records"
    }
}
