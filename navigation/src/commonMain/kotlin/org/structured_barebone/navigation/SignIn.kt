package org.structured_barebone.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.LocalHeaderActions
import org.structured_barebone.ui.SafeArea
import org.structured_barebone.ui.resources.Res
import org.structured_barebone.ui.resources.action_cancel
import org.structured_barebone.ui.resources.action_sign_in

/** The navigator of the page around a composable. */
internal val LocalAppNavigator = staticCompositionLocalOf<AppNavigator> { error("Only available in SetupNavGraph") }

/**
 * Lets a guest sign in from anywhere on a page or in a slot; see [AppNavigator.signIn]. It is not there for a signed-in
 * user, nor in an app without accounts.
 *
 * @param continueAt the route to open after signing in; without it the current page stays.
 */
@Composable
fun SignInButton(modifier: Modifier = Modifier, continueAt: Any? = null) {
    val navigator = LocalAppNavigator.current
    if (!LocalVisibleFeatures.current.isGuest) return
    Button(onClick = { navigator.signIn(continueAt) }, modifier = modifier) { Text(stringResource(Res.string.action_sign_in)) }
}

/** The sign-in screen in place of the page it was opened from. The header actions of the app do not belong here. */
@Composable
internal fun SignInOverlay(onCancel: () -> Unit, signIn: @Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
    TextButton(
        onClick = onCancel,
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(Spacing.sm),
    ) { Text(stringResource(Res.string.action_cancel)) }
    CompositionLocalProvider(LocalHeaderActions provides {}) { SafeArea { signIn() } }
}
