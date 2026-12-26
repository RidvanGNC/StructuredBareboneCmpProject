package org.structured_barebone.packages.account

import kotlinx.serialization.Serializable
import org.koin.mp.KoinPlatform
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.SlotContent
import org.structured_barebone.navigation.page
import org.structured_barebone.navigation.route.Screen
import org.structured_barebone.packages.account.di.accountModule
import org.structured_barebone.packages.account.session.SessionFarewell
import org.structured_barebone.packages.account.ui.AccountSection
import org.structured_barebone.packages.account.ui.ChangePasswordScreen
import org.structured_barebone.packages.account.ui.DeleteAccountScreen
import org.structured_barebone.packages.account.ui.SessionsScreen

/**
 * What the installed package offers. Resetting and changing the password and the list of sessions are always part of it.
 *
 * @property registration whether people can create an account in the app. The confirmation of an address stays either way.
 * @property deletion whether users can delete their account. Off by default, because the backend has no endpoint for it
 * yet (its gap BE-11). An app store asks for it in an app that offers [registration].
 */
data class AccountOptions(val registration: Boolean = true, val deletion: Boolean = false)

/**
 * The account pages for accounts with email and password: register, confirm the address and reset the password around
 * the sign-in screen; change the password, end sessions and delete the account behind the profile page. Nothing of it
 * shows without a backend.
 */
fun accountFeature(options: AccountOptions = AccountOptions()) = AppFeature(
    module = FeatureModule(
        id = "account",
        version = "1.0.0",
        koinModules = listOf(accountModule(options)),
        onSignedIn = { farewell().signedIn() },
        onSessionEnded = { farewell().sessionEnded() },
    ),
    pages = listOfNotNull(
        page<ChangePasswordPage>(parent = Screen.Profile::class) { _, navigator -> ChangePasswordScreen(navigator::back) },
        page<SessionsPage>(parent = Screen.Profile::class) { _, navigator -> SessionsScreen(navigator::back) },
        if (options.deletion) {
            page<DeleteAccountPage>(parent = Screen.Profile::class) { _, navigator -> DeleteAccountScreen(navigator::back) }
        } else {
            null
        },
    ),
    slots = listOf(SlotContent(AppSlot.PROFILE) { navigator -> AccountSection(options, navigator) }),
    signInLinks = listOf(AccountLinks.CONFIRM_EMAIL, AccountLinks.RESET_PASSWORD),
)

/** The paths of the links in the messages to the user, the same as in the web base. */
internal object AccountLinks {
    const val CONFIRM_EMAIL = "/confirm-email"
    const val RESET_PASSWORD = "/reset-password"
}

private fun farewell(): SessionFarewell = KoinPlatform.getKoin().get()

@Serializable
internal data object ChangePasswordPage

@Serializable
internal data object SessionsPage

@Serializable
internal data object DeleteAccountPage
