package org.structured_barebone.cmp_project

import org.koin.compose.viewmodel.koinViewModel
import org.structured_barebone.cmp_project.resources.Res
import org.structured_barebone.cmp_project.resources.nav_home
import org.structured_barebone.cmp_project.resources.nav_profile
import org.structured_barebone.data.implementation.SampleGuestAccess.Companion.SAMPLE_RECORDS
import org.structured_barebone.feature.FeatureAccess.Companion.OPEN_TO_GUESTS
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.FeatureSlot
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.page
import org.structured_barebone.navigation.route.Screen
import org.structured_barebone.profile.ProfileScreen
import org.structured_barebone.template.SampleRecordScreen
import org.structured_barebone.template.TemplateScreen
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.ic_home
import org.structured_barebone.ui.resources.ic_profile
import org.structured_barebone.viewmodel.SessionViewModel

/** The pages and menu entries of the template itself. A product changes them in `InstalledFeatures.kt`, not here. */
val baseFeature = AppFeature(
    module = FeatureModule(id = "base", version = "1.0.0"),
    startPage = Screen.Template,
    menu = listOf(
        MenuEntry(Screen.Template, Res.string.nav_home, UiRes.drawable.ic_home, order = 100),
        MenuEntry(Screen.Profile, Res.string.nav_profile, UiRes.drawable.ic_profile, order = 200),
    ),
    pages = listOf(
        page<Screen.Template>(guestContent = OPEN_TO_GUESTS) { _, navigator ->
            TemplateScreen(
                onOpenRecord = { navigator.open(Screen.SampleRecord(it)) },
                onSignIn = navigator::signIn,
                sections = { FeatureSlot(AppSlot.HOME, navigator) },
            )
        },
        page<Screen.SampleRecord>(parent = Screen.Template::class, guestContent = SAMPLE_RECORDS) { route, navigator ->
            SampleRecordScreen(route.id, onBack = navigator::back)
        },
        page<Screen.Profile>(guestContent = OPEN_TO_GUESTS, links = listOf("/account")) { _, navigator ->
            val session: SessionViewModel = koinViewModel()
            ProfileScreen(
                onSignOut = session::signOut,
                onSignIn = navigator::signIn,
                sections = { FeatureSlot(AppSlot.PROFILE, navigator) },
            )
        },
    ),
)
