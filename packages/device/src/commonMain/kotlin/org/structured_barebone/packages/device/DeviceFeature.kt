package org.structured_barebone.packages.device

import kotlinx.serialization.Serializable
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.SlotContent
import org.structured_barebone.navigation.page
import org.structured_barebone.navigation.route.Screen
import org.structured_barebone.packages.device.di.deviceModule
import org.structured_barebone.packages.device.ui.DeviceSection
import org.structured_barebone.packages.device.ui.DevicesScreen

/**
 * What the installed package offers. The backend tells the app neither of these, so they have to agree with its settings.
 *
 * @property openRegistration whether a device may start without a pairing code, with data of its own
 * (`Devices:OpenRegistration` of the backend, off there as well).
 * @property permissions what every group of devices may do (`Devices:DefaultPermissions`). A page that declares a permission
 * which is not named here stays hidden.
 */
data class DeviceOptions(val openRegistration: Boolean = false, val permissions: Set<String> = emptySet())

/**
 * Signs in with the key of the device instead of an account: a pairing screen in place of the sign-in form, and a page to add
 * and remove devices behind the profile page. For a backend with the `Devices` module (`--auth devices`).
 */
fun deviceFeature(options: DeviceOptions = DeviceOptions()) = AppFeature(
    module = FeatureModule(
        id = "device",
        version = "1.0.0",
        koinModules = listOf(deviceModule(options)),
        // Its pages belong to accounts with email and password, and the sign-in screen can only be replaced once.
        excludes = setOf("account"),
    ),
    pages = listOf(page<DevicesPage>(parent = Screen.Profile::class) { _, navigator -> DevicesScreen(navigator::back) }),
    slots = listOf(SlotContent(AppSlot.PROFILE) { navigator -> DeviceSection(navigator) }),
)

@Serializable
internal data object DevicesPage
