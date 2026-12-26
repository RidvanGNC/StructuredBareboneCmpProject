package org.structured_barebone.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import org.jetbrains.compose.resources.stringResource
import org.structured_barebone.shared.format.decimalInput
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.Spacing
import org.structured_barebone.ui.resources.Res
import org.structured_barebone.ui.resources.action_hide_password
import org.structured_barebone.ui.resources.action_show_password

/**
 * Single-line outlined text field with an optional localized error line.
 *
 * @param imeAction the action key of a software keyboard. Inside a [Form] it is "Next" unless given; pass
 * [ImeAction.Done] to the last field.
 * @param contentType what a password manager or the system may fill in here.
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = defaultImeAction(),
    contentType: ContentType? = null,
) = SingleLineField(value, onValueChange, label, modifier, error, enabled, keyboardType, imeAction, contentType)

/**
 * Password field with a text toggle to reveal the value.
 *
 * @param contentType [ContentType.NewPassword] where the user picks a password, so that a password manager offers one.
 */
@Composable
fun PasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = defaultImeAction(),
    contentType: ContentType = ContentType.Password,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    SingleLineField(
        value, onValueChange, label, modifier, error, enabled, KeyboardType.Password, imeAction, contentType,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            TextButton(onClick = { visible = !visible }) {
                Text(stringResource(if (visible) Res.string.action_hide_password else Res.string.action_show_password))
            }
        },
    )
}

/**
 * Field for a number, shown with the decimal separator of the language. [value] always uses a point and can be
 * unfinished while the user types; `toDecimalOrNull()` turns it into the number to send. Anything else is not accepted.
 *
 * @param maxFractionDigits 0 for whole numbers.
 */
@Composable
fun NumberTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    maxFractionDigits: Int = 0,
    allowNegative: Boolean = false,
    imeAction: ImeAction = defaultImeAction(),
) {
    val separator = rememberValueFormatter().decimalSeparator
    SingleLineField(
        value,
        onValueChange = { typed -> decimalInput(typed, maxFractionDigits, allowNegative)?.let(onValueChange) },
        label, modifier, error, enabled,
        keyboardType = when {
            allowNegative -> KeyboardType.Ascii // The number pads of iOS have no minus sign.
            maxFractionDigits > 0 -> KeyboardType.Decimal
            else -> KeyboardType.Number
        },
        imeAction, contentType = null,
        visualTransformation = {
            TransformedText(AnnotatedString(it.text.replace('.', separator)), OffsetMapping.Identity)
        },
    )
}

/** Text of several lines: Enter starts a new line, Tab goes to the next field. It grows with the text up to [maxLines]. */
@Composable
fun MultilineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    minLines: Int = 3,
    maxLines: Int = 8,
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth().fieldError(error).onPreviewKeyEvent { event ->
            val tab = event.key == Key.Tab
            if (tab && event.type == KeyEventType.KeyDown) {
                focus.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
            }
            tab
        },
        enabled = enabled,
        minLines = minLines,
        maxLines = maxLines,
        isError = error != null,
        supportingText = errorLine(error),
    )
}

/** One choice out of [options] from a menu; use `ChoiceRow` when all options should stay visible. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceField(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: String,
    optionLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, onExpandedChange = { expanded = it && enabled }, modifier) {
        OutlinedTextField(
            value = selected?.let { optionLabel(it) }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            modifier = Modifier
                .fillMaxWidth()
                .fieldError(error)
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
            enabled = enabled,
            singleLine = true,
            isError = error != null,
            supportingText = errorLine(error),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        )
        ExposedDropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

/** A box to tick with its text, such as a confirmation; the whole row is the target. */
@Composable
fun CheckboxField(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .fieldError(error),
    ) {
        Row(
            modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = if (error == null) {
                    CheckboxDefaults.colors()
                } else {
                    CheckboxDefaults.colors(uncheckedColor = MaterialTheme.colorScheme.error)
                },
            )
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = Spacing.xs),
            )
        }
    }
}

@Composable
private fun SingleLineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    error: String?,
    enabled: Boolean,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    contentType: ContentType?,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val submit = LocalFormSubmit.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier
            .fillMaxWidth()
            .fieldError(error)
            .then(if (contentType == null) Modifier else Modifier.semantics { this.contentType = contentType })
            .submitOnEnter(submit),
        enabled = enabled,
        singleLine = true,
        isError = error != null,
        supportingText = errorLine(error),
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = submitActions(submit),
        trailingIcon = trailingIcon,
    )
}

@Composable
private fun defaultImeAction(): ImeAction = if (LocalFormSubmit.current == null) ImeAction.Unspecified else ImeAction.Next

/** Screen readers say what is wrong with the field instead of a general "invalid input". */
private fun Modifier.fieldError(text: String?): Modifier = if (text == null) this else semantics { error(text) }

private fun errorLine(text: String?): (@Composable () -> Unit)? =
    text?.let { { Text(it, color = MaterialTheme.colorScheme.error) } }
