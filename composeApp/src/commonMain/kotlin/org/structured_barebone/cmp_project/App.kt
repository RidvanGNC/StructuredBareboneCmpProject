package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.filterNotNull
import org.koin.compose.currentKoinScope
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.SessionState
import org.structured_barebone.data.client.UpdateGate
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.login.SignInScreen
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.AppGate
import org.structured_barebone.navigation.AppLinks
import org.structured_barebone.navigation.SetupNavGraph
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.theme.AppTheme
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.LoadingIndicator
import org.structured_barebone.ui.MessageBanner
import org.structured_barebone.viewmodel.AppearanceViewModel
import org.structured_barebone.viewmodel.LanguageViewModel
import org.structured_barebone.viewmodel.SessionViewModel

/**
 * The app shell: theme, language, the update gate and the sign-in gate around the navigation. The host calls [startApp]
 * first, which also decides the features whose pages are shown here.
 */
@Composable
fun App() {
    val languageViewModel: LanguageViewModel = koinViewModel()
    val appearanceViewModel: AppearanceViewModel = koinViewModel()
    val sessionViewModel: SessionViewModel = koinViewModel()
    val language by languageViewModel.language.collectAsStateWithLifecycle()
    val themeMode by appearanceViewModel.themeMode.collectAsStateWithLifecycle()
    val session by sessionViewModel.session.collectAsStateWithLifecycle()

    val gate = currentKoinScope().getOrNull<AppGate>().takeIf { session.state == SessionState.SIGNED_IN }
    val gateScope = gate?.scope?.collectAsStateWithLifecycle()?.value
    val openScope = gate?.opened?.collectAsStateWithLifecycle()?.value
    // The gate stands in place of the pages until the scope they are built for is open.
    val closedGate = gate.takeUnless { gateScope != null && gateScope == openScope }

    val links: AppLinks = koinInject()
    links.SaveWaitingPage()
    if (session.state == SessionState.SIGNED_IN) LaunchedEffect(links) {
        links.signIn.filterNotNull().collect { links.refuseSignInLink() }
    }

    // Resources read the process locale while a composition is built: set it before anything below is built.
    remember(language) { applyAppLocale(language) }

    // Everything the user opened belongs to the session: the back stack, the view models and the saved state go when
    // the scope changes. The signed-out state is a scope too, so the sign-in form starts empty after a sign-out. A guest
    // who signs in keeps the scope and the open page, also through a gate; another scope of the gate drops them.
    key(session.scopeId) { key(pageGeneration(gateScope)) {
        // Outside the language rebuild, so the user stays on the same screen when the language changes.
        val screens = rememberViewModelStoreOwner()
        val navController = rememberNavController()
        CompositionLocalProvider(LocalViewModelStoreOwner provides screens) {
            RebuildOnLanguageChange(language) {
                AppTheme(mode = themeMode) {
                    ProvideMessageTexts {
                        OfflineNotice { AppContent(session.state, navController, closedGate, gateScope) }
                    }
                }
            }
        }
    } }
}

@Composable
private fun AppContent(session: SessionState, navController: NavHostController, gate: AppGate?, gateScope: String?) {
    val features: AppFeatures = koinInject()
    val access: FeatureAccess = koinInject()
    val config: AppConfig = koinInject()
    val updateGate: UpdateGate = koinInject()
    val messages: AppMessages = koinInject()
    val updateRequired by updateGate.required.collectAsStateWithLifecycle()
    val message by messages.current.collectAsStateWithLifecycle()
    // Keeps what a guest has entered while a gate stands in place of the page.
    val pages = rememberSaveableStateHolder()

    Column(modifier = Modifier.fillMaxSize()) {
        message?.let {
            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(Spacing.sm)) {
                MessageBanner(it, onDismiss = messages::dismiss)
            }
        }
        // The message strip already left the status bar free; the screen below must not do it again.
        val consumed = if (message != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier
        Box(modifier = Modifier.weight(1f).then(consumed)) {
            when {
                updateRequired -> UpdateRequiredScreen(config.updateUrl)
                session == SessionState.CHECKING -> LoadingIndicator()
                session == SessionState.SIGNED_OUT -> Box(modifier = Modifier.safeDrawingPadding()) { SignInScreen() }
                gate != null -> gate.content(gateScope)
                else -> pages.SaveableStateProvider("pages") {
                    SetupNavGraph(features, access, navController, koinInject<AppLinks>(), signIn = { SignInScreen() })
                }
            }
        }
    }
}
