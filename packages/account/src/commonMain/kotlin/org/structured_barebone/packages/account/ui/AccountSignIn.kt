package org.structured_barebone.packages.account.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.login.LoginScreen
import org.structured_barebone.navigation.AppLinks
import org.structured_barebone.navigation.AppNavHost
import org.structured_barebone.packages.account.AccountLinks
import org.structured_barebone.packages.account.AccountOptions
import org.structured_barebone.packages.account.resources.*
import org.structured_barebone.shared.model.ErrorCodes

@Serializable
internal data object SignInPage

@Serializable
internal data class RegisterPage(val email: String)

/** @property email empty when a link opened the page. */
@Serializable
internal data class ConfirmEmailPage(val email: String)

@Serializable
internal data class ForgotPasswordPage(val email: String)

@Serializable
internal data class ResetPasswordPage(val email: String)

/**
 * The sign-in screen with the account pages around it. They have a back stack of their own, in which every page stands
 * directly on the sign-in form: back always returns there. It takes the space it gets, so it can be shown anywhere. The
 * sample accounts have no server that could register anybody; with them there is only the form.
 */
@Composable
internal fun AccountSignIn(options: AccountOptions) {
    if (!koinInject<AppConfig>().hasBackend) return LoginScreen()

    val navController = rememberNavController()
    val pages: NavGraphBuilder.() -> Unit = remember(navController, options) { { addPages(navController, options) } }
    AppNavHost(navController, startPage = SignInPage, graph = pages)

    val link by koinInject<AppLinks>().signIn.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        val page = when (link?.path) {
            AccountLinks.CONFIRM_EMAIL -> ConfirmEmailPage(email = "")
            AccountLinks.RESET_PASSWORD -> ResetPasswordPage(email = "")
            else -> return@LaunchedEffect
        }
        // The page that waits for the message may be open already. It takes the link either way, see MailedCodeField.
        if (navController.currentDestination?.hasRoute(page::class) != true) navController.open(page)
    }
}

private fun NavController.open(page: Any) = navigate(page) {
    popUpTo(SignInPage)
    launchSingleTop = true
}

private fun NavGraphBuilder.addPages(navController: NavController, options: AccountOptions) {
    val backToSignIn: () -> Unit = { navController.popBackStack(SignInPage, inclusive = false) }
    fun open(page: Any) = navController.open(page)

    composable<SignInPage> {
        LoginScreen(
            links = { email ->
                Column {
                    if (options.registration) {
                        TextButton(onClick = { open(RegisterPage(email)) }) { Text(stringResource(Res.string.account_register_title)) }
                    }
                    TextButton(onClick = { open(ForgotPasswordPage(email)) }) { Text(stringResource(Res.string.account_forgot_link)) }
                }
            },
            onRefused = { code, email ->
                val unconfirmed = code == ErrorCodes.EMAIL_NOT_CONFIRMED
                if (unconfirmed) open(ConfirmEmailPage(email))
                unconfirmed
            },
        )
    }
    composable<RegisterPage> { entry ->
        RegisterScreen(entry.toRoute<RegisterPage>().email, onRegistered = { open(ConfirmEmailPage(it)) }, onBack = backToSignIn)
    }
    composable<ConfirmEmailPage> { entry ->
        ConfirmEmailScreen(entry.toRoute<ConfirmEmailPage>().email, onConfirmed = backToSignIn, onBack = backToSignIn)
    }
    composable<ForgotPasswordPage> { entry ->
        ForgotPasswordScreen(entry.toRoute<ForgotPasswordPage>().email, onContinue = { open(ResetPasswordPage(it)) }, onBack = backToSignIn)
    }
    composable<ResetPasswordPage> { entry ->
        val email = entry.toRoute<ResetPasswordPage>().email
        ResetPasswordScreen(onNewMessage = { open(ForgotPasswordPage(email)) }, onReset = backToSignIn, onBack = backToSignIn)
    }
}
