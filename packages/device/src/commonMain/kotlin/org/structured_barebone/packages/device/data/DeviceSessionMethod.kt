package org.structured_barebone.packages.device.data

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.SessionMethod
import org.structured_barebone.data.client.requireSuccess
import org.structured_barebone.data.client.withoutSessionHeaders
import org.structured_barebone.data.model.ProblemDetails
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.data.model.TokenPair

/**
 * Keeps the session alive with the key of the device. The backend has no refresh token and never replaces the key: every
 * exchange gives a new access token for the same [DeviceCredentials], which the session stores as its refresh token.
 */
internal class DeviceSessionMethod(private val config: AppConfig) : SessionMethod {
    override suspend fun refresh(client: HttpClient, refreshToken: String): TokenPair {
        val device = DeviceCredentials.fromSecret(refreshToken) ?: throw refusedKey()
        val token: DeviceTokenResponse = client.post(config.url(DevicePaths.TOKEN)) {
            contentType(ContentType.Application.Json)
            setBody(DeviceTokenRequest(device.deviceId, device.key))
        }.requireSuccess().body()
        return TokenPair(token.accessToken, refreshToken)
    }

    /**
     * Only the refusal of the key itself. The key cannot be had again, and the last device of a group takes the way to its
     * data along, so no other 400 or 401, for example from a server that has the module switched off, may delete it.
     */
    override fun isRejection(error: ServerException): Boolean = error.problem?.code == DeviceErrorCodes.INVALID_KEY

    /**
     * Takes the device out of its group for good. The app forgets the key anyway; without this the entry would stay in the
     * list and count against the largest number of devices.
     */
    override suspend fun revoke(client: HttpClient, refreshToken: String) {
        val device = DeviceCredentials.fromSecret(refreshToken) ?: return
        client.delete(config.url("${DevicePaths.DEVICES}/${device.deviceId}")) { withoutSessionHeaders() }
    }
}

/** What the server answers to a key it does not accept, for places where the app itself finds out. */
internal fun refusedKey() = ServerException(401, ProblemDetails(code = DeviceErrorCodes.INVALID_KEY))
