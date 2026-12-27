package org.structured_barebone.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import org.structured_barebone.theme.IconSize
import org.structured_barebone.theme.LineWidth

/** What the Enter key does in the single-line fields around it; null outside a [Form]. */
internal val LocalFormSubmit = compositionLocalOf<(() -> Unit)?> { null }

/**
 * The fields of a form. The Enter key of a hardware keyboard calls [onSubmit] from every single-line field, as on the
 * web; on a software keyboard the action key goes to the next field and the last field, with `ImeAction.Done`, submits.
 * [onSubmit] does the same as the button of the form, so it must ignore a call while a request is under way.
 */
@Composable
fun Form(onSubmit: () -> Unit, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalFormSubmit provides onSubmit, content = content)

/** An error that belongs to no field, above or below the fields; screen readers announce it at once. */
@Composable
fun FormErrorLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Assertive },
    )
}

/**
 * The button of a form. While [submitting] it shows progress instead of its [label] and ignores a press. It only looks and
 * reads as disabled then: a button that is disabled loses the focus, and the keyboard user starts again at the first field.
 */
@Composable
fun SubmitButton(label: String, submitting: Boolean, onClick: () -> Unit) {
    val colors = ButtonDefaults.buttonColors()
    Button(
        onClick = { if (!submitting) onClick() },
        modifier = Modifier.semantics {
            if (submitting) {
                contentDescription = label
                disabled()
            }
        },
        colors = if (submitting) colors.copy(colors.disabledContainerColor, colors.disabledContentColor) else colors,
    ) {
        if (submitting) {
            CircularProgressIndicator(modifier = Modifier.size(IconSize.sm), strokeWidth = LineWidth.thick)
        } else {
            Text(label)
        }
    }
}

/** Hardware Enter submits. A button inside the field, such as "Show", keeps its own Enter: only the text itself counts. */
@Composable
internal fun Modifier.submitOnEnter(submit: (() -> Unit)?): Modifier {
    if (submit == null) return this
    var textFocused by remember { mutableStateOf(false) }
    return onFocusChanged { textFocused = it.isFocused }.onPreviewKeyEvent { event ->
        val enter = textFocused && (event.key == Key.Enter || event.key == Key.NumPadEnter)
        if (enter && event.type == KeyEventType.KeyDown) submit()
        enter
    }
}

/** The action key of a software keyboard: "Done" and "Go" close the keyboard and submit. */
internal fun submitActions(submit: (() -> Unit)?): KeyboardActions = if (submit == null) {
    KeyboardActions.Default
} else {
    KeyboardActions(
        onDone = {
            defaultKeyboardAction(ImeAction.Done)
            submit()
        },
        onGo = {
            defaultKeyboardAction(ImeAction.Done)
            submit()
        },
    )
}
