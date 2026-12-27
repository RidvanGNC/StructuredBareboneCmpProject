package org.structured_barebone.packages.sample

import kotlinx.serialization.Serializable
import org.structured_barebone.feature.FeatureAccess.Companion.OPEN_TO_GUESTS
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.SlotContent
import org.structured_barebone.navigation.page
import org.structured_barebone.packages.sample.di.sampleModule
import org.structured_barebone.packages.sample.resources.Res
import org.structured_barebone.packages.sample.resources.ic_workspace
import org.structured_barebone.packages.sample.resources.nav_samples
import org.structured_barebone.packages.sample.ui.SampleHomeSection
import org.structured_barebone.packages.sample.ui.SampleRecordScreen
import org.structured_barebone.packages.sample.ui.WorkspaceScreen

/** The samples of the template in one value: what a feature can bring, with fixture data. Remove it from a product. */
val sampleFeature = AppFeature(
    module = FeatureModule(id = "sample", version = "1.0.0", koinModules = listOf(sampleModule)),
    pages = listOf(
        page<WorkspacePage>(guestContent = OPEN_TO_GUESTS, links = listOf("/samples")) { _, navigator ->
            WorkspaceScreen(onOpenRecord = { navigator.open(SampleRecordPage(it)) }, onSignIn = navigator::signIn)
        },
        page<SampleRecordPage>(
            parent = WorkspacePage::class,
            guestContent = SAMPLE_RECORDS,
            links = listOf("/samples/{id}"),
        ) { route, navigator ->
            SampleRecordScreen(route.id, onBack = navigator::back)
        },
    ),
    menu = listOf(MenuEntry(WorkspacePage, Res.string.nav_samples, Res.drawable.ic_workspace, order = 50)),
    startPage = WorkspacePage,
    slots = listOf(
        SlotContent(AppSlot.HOME, guestContent = OPEN_TO_GUESTS) { navigator ->
            SampleHomeSection(onOpen = { navigator.openTopLevel(WorkspacePage) })
        },
    ),
)

/** The key under which guests see the first records. */
internal const val SAMPLE_RECORDS = "sample.records"

@Serializable
internal data object WorkspacePage

/** One fixture record: the example of a page with a parameter. */
@Serializable
internal data class SampleRecordPage(val id: Int)
