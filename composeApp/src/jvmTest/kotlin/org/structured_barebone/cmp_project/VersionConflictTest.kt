package org.structured_barebone.cmp_project

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import org.structured_barebone.shared.model.ThemeMode
import org.structured_barebone.theme.AppTheme
import org.structured_barebone.ui.VersionConflictCard
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class VersionConflictTest {
    private val originalLocale = Locale.getDefault()

    @BeforeTest
    fun setUp() = Locale.setDefault(Locale.ENGLISH)

    @AfterTest
    fun tearDown() = Locale.setDefault(originalLocale)

    @Test
    fun a_version_conflict_is_announced_and_offers_the_current_record() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            runDesktopComposeUiTest(width = 420, height = 200) {
                var loading by mutableStateOf(false)
                setContent {
                    AppTheme(mode = mode) { VersionConflictCard(onLoadCurrent = { loading = true }, loading = loading) }
                }
                val file = File("build/ui-shots/version-conflict-${mode.name.lowercase()}.png").also { it.parentFile.mkdirs() }
                ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
                onNodeWithText("Someone else changed this record. Load the current version and try again.")
                    .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))

                onNodeWithText("Load current version").assertIsEnabled().performClick()

                onNodeWithText("Load current version").assertIsNotEnabled()
            }
        }
    }
}
