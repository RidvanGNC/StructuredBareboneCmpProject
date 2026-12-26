package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.cmp_project.resources.Res
import org.structured_barebone.cmp_project.resources.home_empty
import org.structured_barebone.cmp_project.resources.nav_home
import org.structured_barebone.navigation.AppNavigator
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.FeatureSlot
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.ScreenHeader

/** The home page of the base: the sections that the installed features put into [AppSlot.HOME]. */
@Composable
internal fun HomeScreen(navigator: AppNavigator) = Column {
    ScreenHeader(stringResource(Res.string.nav_home))
    ScreenBody {
        FeatureSlot(AppSlot.HOME, navigator) {
            Text(
                stringResource(Res.string.home_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
