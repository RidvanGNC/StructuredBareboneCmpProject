package org.structured_barebone.login

import androidx.compose.runtime.Composable
import org.koin.compose.currentKoinScope

/**
 * The sign-in screen of a product that signs in without email and password. Registered in Koin it replaces
 * [LoginScreen]; it opens the session with `TokenProvider.save`, and the app shell then shows the app.
 */
class SignInContent(val content: @Composable () -> Unit)

/** What the app shell shows while nobody is signed in. */
@Composable
fun SignInScreen() {
    val replacement = currentKoinScope().getOrNull<SignInContent>()
    if (replacement == null) LoginScreen() else replacement.content()
}
