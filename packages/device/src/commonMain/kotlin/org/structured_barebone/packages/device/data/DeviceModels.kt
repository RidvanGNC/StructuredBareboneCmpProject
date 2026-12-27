package org.structured_barebone.packages.device.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/** @property pairingCode null starts a new group; the server allows it only with open registration. */
@Serializable
internal class RegisterDeviceRequest(val name: String, val pairingCode: String?)

/**
 * What the server hands out once, when the device is registered. The [key] is the lasting secret of the device: it goes into
 * the secure key store and to the token endpoint and nowhere else. Not a data class, so no text contains it.
 *
 * @property groupId the devices of one group see the same data; for the backend the group is the user.
 */
@Serializable
internal class DeviceCredentials(val deviceId: String, val groupId: String, val key: String) {
    /** The form in which the session keeps it, in place of a refresh token. */
    fun toSecret(): String = Json.encodeToString(serializer(), this)

    companion object {
        /** Null for anything else, for example the refresh token of an earlier version of the app that had accounts. */
        fun fromSecret(secret: String): DeviceCredentials? = try {
            Json.decodeFromString(serializer(), secret)
        } catch (_: SerializationException) {
            null
        }
    }
}

@Serializable
internal class DeviceTokenRequest(val deviceId: String, val key: String)

@Serializable
internal class DeviceTokenResponse(val accessToken: String)

/**
 * A device of the own group.
 *
 * @property lastSeenAt when it last got an access token, which it does every 10 to 15 minutes while it is used.
 */
@Serializable
internal data class Device(
    val id: String,
    val name: String,
    val registeredAt: Instant,
    val lastSeenAt: Instant?,
    val isCurrent: Boolean,
)

/** Lets one new device into the group. Whoever has the [code] gets in, so it is as secret as a key; hence no data class. */
@Serializable
internal class PairingCode(val code: String, val expiresAt: Instant)
