package org.structured_barebone.packages.device.data

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.SessionMethod
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.domain.UserRepository
import org.structured_barebone.data.implementation.BaseRepository
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.Result

/** Endpoints of the backend's devices module; see `contracts/backend/v1.devices.json`. */
internal object DevicePaths {
    const val DEVICES = "/devices"
    const val REGISTER = "/devices/register"
    const val TOKEN = "/devices/token"
    const val PAIRING_CODES = "/devices/pairing-codes"
}

/** The error codes of these endpoints. */
internal object DeviceErrorCodes {
    /** The device is unknown, its key is wrong, or it was removed; the server does not say which. */
    const val INVALID_KEY = "devices.invalid_key"

    /** The code is unknown, too old or already used; the server does not say which. */
    const val INVALID_CODE = "devices.pairing_code.invalid"
    const val REGISTRATION_CLOSED = "devices.registration.closed"

    /** The code can be used again once there is room. */
    const val LIMIT_REACHED = "devices.group.limit_reached"

    /** Another device changed the group at the same moment; nothing was done. */
    const val CONFLICT = "devices.group.conflict"
    const val DEVICE_NOT_FOUND = "devices.device.not_found"
}

/**
 * The device endpoints, and who is signed in: the device itself.
 *
 * @param permissions see `DeviceOptions`; the server names none.
 */
internal class DeviceRepository(
    private val httpClient: HttpClient,
    private val config: AppConfig,
    private val tokens: TokenProvider,
    private val method: SessionMethod,
    private val permissions: Set<String>,
) : BaseRepository(), UserRepository {
    /**
     * Registers this device and opens its session. The server shows the key only in this answer, and the code is used up:
     * leaving the screen does not stop it, and when the first access token does not arrive, the key is kept all the same and
     * the first request of the app gets one.
     *
     * @param pairingCode null starts a new group with open registration.
     */
    suspend fun register(name: String, pairingCode: String?): Result<Unit> = withContext(NonCancellable) {
        safeCall {
            val device: DeviceCredentials = httpClient.post(config.url(DevicePaths.REGISTER)) {
                contentType(ContentType.Application.Json)
                setBody(RegisterDeviceRequest(name.trim(), pairingCode))
            }.body()
            val secret = device.toSecret()
            val accessToken = try {
                method.refresh(httpClient, secret).accessToken
            } catch (_: Exception) {
                NO_ACCESS_TOKEN
            }
            tokens.save(accessToken, secret)
        }
    }

    /**
     * The devices of the group, this one among them. A device that was removed can still ask while its access token lasts,
     * and does not find itself in the answer.
     */
    suspend fun devices(): Result<List<Device>> = asDevice {
        httpClient.get(config.url(DevicePaths.DEVICES)).body<List<Device>>().also { all ->
            if (all.none { it.isCurrent }) throw refusedKey()
        }
    }

    /** A code for one more device. It makes the code before it invalid. */
    suspend fun createPairingCode(): Result<PairingCode> =
        asDevice { httpClient.post(config.url(DevicePaths.PAIRING_CODES)).body() }

    /** For good. The access token the device has works for up to 15 minutes more. Makes an open pairing code invalid. */
    suspend fun remove(id: String): Result<Unit> =
        asDevice { httpClient.delete(config.url("${DevicePaths.DEVICES}/$id")) }

    override suspend fun profile(): Result<UserProfile> = when (val result = devices()) {
        is Result.Error -> result
        is Result.Success -> Result.Success(
            UserProfile(
                id = tokens.refreshToken()?.let(DeviceCredentials::fromSecret)?.groupId.orEmpty(),
                email = "",
                displayName = result.data.first { it.isCurrent }.name,
                permissions = permissions,
            ),
        )
    }

    /** Ends the session when the server no longer accepts this device. Its refusal does not ask for a new access token. */
    private suspend fun <T> asDevice(call: suspend () -> T): Result<T> {
        val session = tokens.sessionId.value
        return safeCall { call() }.also {
            if (session != null && (it as? Result.Error)?.error?.code == DeviceErrorCodes.INVALID_KEY) tokens.clear(session)
        }
    }

    private companion object {
        /** No token, so the server asks for a new one. */
        const val NO_ACCESS_TOKEN = "none"
    }
}
