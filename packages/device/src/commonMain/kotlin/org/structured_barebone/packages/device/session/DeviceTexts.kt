package org.structured_barebone.packages.device.session

import org.structured_barebone.packages.device.data.DeviceErrorCodes
import org.structured_barebone.packages.device.resources.*
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.ui.MessageTexts

/** The codes of the texts this package shows as a message or at a field. */
internal object DeviceTexts {
    const val NAME_LENGTH = "device.name_length"
    const val CODE_COPIED = "device.code_copied"
    const val CODE_NOT_COPIED = "device.code_not_copied"

    val table = MessageTexts(
        mapOf(
            NAME_LENGTH to Res.string.device_error_name,
            CODE_COPIED to Res.string.device_code_copied,
            CODE_NOT_COPIED to Res.string.device_code_not_copied,
            // The text of the base says "sign in again", which nobody can do here.
            ErrorCodes.SESSION_EXPIRED to Res.string.device_error_removed,
            DeviceErrorCodes.INVALID_KEY to Res.string.device_error_removed,
            DeviceErrorCodes.INVALID_CODE to Res.string.device_error_code,
            DeviceErrorCodes.REGISTRATION_CLOSED to Res.string.device_error_closed,
            DeviceErrorCodes.LIMIT_REACHED to Res.string.device_error_limit,
            DeviceErrorCodes.CONFLICT to Res.string.device_error_conflict,
        ),
    )
}
