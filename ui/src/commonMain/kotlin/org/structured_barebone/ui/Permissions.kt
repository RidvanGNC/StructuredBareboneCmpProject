package org.structured_barebone.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.koin.compose.koinInject
import org.structured_barebone.feature.UserPermissions

/**
 * True while the user holds every one of [permissions], to show or enable a part of a screen:
 * `if (hasPermissions("notes.note.delete")) DeleteButton()`. It follows a change of the permissions by itself. The
 * server still authorizes the operation behind the button.
 */
@Composable
fun hasPermissions(vararg permissions: String): Boolean {
    val user: UserPermissions = koinInject()
    val wanted = permissions.toSet()
    var held by remember(user, wanted) { mutableStateOf(user.holdsAll(wanted)) }
    LaunchedEffect(user, wanted) { user.changes.collect { held = user.holdsAll(wanted) } }
    return held
}
