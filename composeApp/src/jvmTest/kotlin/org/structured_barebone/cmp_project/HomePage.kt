package org.structured_barebone.cmp_project

import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading

/** The title of the home page of the base in English. Its menu entry has the same text but is no heading. */
val homeTitle: SemanticsMatcher = isHeading() and hasText("Home")

@OptIn(ExperimentalTestApi::class)
fun DesktopComposeUiTest.waitForHome() =
    waitUntil("the home page is shown", timeoutMillis = 5_000) { onAllNodes(homeTitle).fetchSemanticsNodes().isNotEmpty() }
