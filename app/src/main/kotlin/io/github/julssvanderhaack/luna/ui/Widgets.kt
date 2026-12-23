package io.github.julssvanderhaack.luna.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.julssvanderhaack.luna.ui.desk.Choice
import io.github.julssvanderhaack.luna.ui.desk.Combo
import io.github.julssvanderhaack.luna.ui.desk.DeskCheck
import io.github.julssvanderhaack.luna.ui.desk.DeskDialog
import io.github.julssvanderhaack.luna.ui.desk.DeskField
import io.github.julssvanderhaack.luna.ui.desk.DeskRadio
import io.github.julssvanderhaack.luna.ui.desk.LocalLook
import io.github.julssvanderhaack.luna.ui.desk.OutlineButton
import io.github.julssvanderhaack.luna.ui.desk.Say
import io.github.julssvanderhaack.luna.ui.desk.mono

/*
 * What dialogs are made of. On the phone, Material's; in desktop mode, desktop Luna's: the
 * dialogs themselves are written once.
 */

@Composable
fun LunaDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    /** How wide it can get in desktop mode. */
    width: Dp = 480.dp,
    /** False: it has to be answered. */
    dismissable: Boolean = true,
    text: @Composable (() -> Unit)? = null,
) {
    if (LocalLook.current != null) return DeskDialog(
        onDismissRequest, title,
        buttons = {
            confirmButton()
            dismissButton?.invoke()
        },
        width, dismissable,
    ) { text?.invoke() }
    AlertDialog(
        onDismissRequest, confirmButton, dismissButton = dismissButton, icon = icon, title = title, text = text,
        properties = DialogProperties(dismissOnBackPress = dismissable, dismissOnClickOutside = dismissable),
    )
}

/**
 * Gives the keyboard to [focus] as soon as what it's in shows up. It goes inside the dialog, next
 * to the field: asked from outside, there would be nothing yet to give it to.
 */
@Composable
fun TakeKeyboard(focus: FocusRequester) = LaunchedEffect(focus) { runCatching { focus.requestFocus() } }

/** One of the buttons at the foot of a dialog. [main]: what the dialog is for. */
@Composable
fun DialogButton(text: String, enabled: Boolean = true, danger: Boolean = false, main: Boolean = true, onClick: () -> Unit) {
    if (LocalLook.current != null) return OutlineButton(text, onClick, primary = main, danger = danger, enabled = enabled)
    TextButton(onClick, enabled = enabled) { Text(text, color = if (danger && enabled) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified) }
}

@Composable
fun CancelButton(onClick: () -> Unit, text: String = io.github.julssvanderhaack.luna.tr("Cancelar")) = DialogButton(text, main = false, onClick = onClick)

@Composable
fun LunaButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    if (LocalLook.current != null) return OutlineButton(text, onClick, modifier, primary = true, danger = danger, enabled = enabled)
    Button(
        onClick, modifier, enabled, colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
    ) { Text(text) }
}

@Composable
fun LunaField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    hint: String? = null,
    more: String? = null,
    error: Boolean = false,
    secret: Boolean = false,
    lines: Int = 1,
    mono: Boolean = false,
    enabled: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    /** Goes after what's typed, and can't be changed. */
    suffix: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    LocalLook.current?.let { l ->
        return Labelled(label, more, error) { m ->
            DeskField(value, onValueChange, modifier.then(m), hint, error, secret, lines, mono, enabled, keyboard = keyboard, actions = actions, trailing = {
                if (suffix != null) Say(suffix, l.text(color = l.muted))
                trailing?.invoke()
            })
        }
    }
    OutlinedTextField(
        value, onValueChange, modifier, enabled, isError = error, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 12,
        label = label?.let { { Text(it) } }, placeholder = hint?.let { { Text(it) } }, supportingText = more?.let { { Text(it) } }, trailingIcon = trailing, suffix = suffix?.let { { Text(it) } },
        textStyle = if (mono) MaterialTheme.typography.bodyMedium.mono() else androidx.compose.material3.LocalTextStyle.current,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None, keyboardOptions = keyboard, keyboardActions = actions,
    )
}

/** The same, for whoever needs the cursor. */
@Composable
fun LunaField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    hint: String? = null,
    error: Boolean = false,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
) {
    if (LocalLook.current != null) return Labelled(label, null, error) { m -> DeskField(value, onValueChange, modifier.then(m), hint, error, keyboard = keyboard, actions = actions) }
    OutlinedTextField(
        value, onValueChange, modifier, isError = error, singleLine = true, label = label?.let { { Text(it) } }, placeholder = hint?.let { { Text(it) } },
        keyboardOptions = keyboard, keyboardActions = actions,
    )
}

/** The desktop puts what a field is above it. */
@Composable
private fun Labelled(label: String?, more: String?, error: Boolean, field: @Composable (Modifier) -> Unit) {
    val l = LocalLook.current!!
    Column(Modifier.padding(top = if (label == null) 0.dp else 6.dp)) {
        if (label != null) Say(label, l.text(color = l.muted), Modifier.padding(bottom = 4.dp))
        field(Modifier.fillMaxWidth())
        if (more != null) Say(more, l.text(0.9f, if (error) l.red else l.muted), Modifier.padding(top = 3.dp), lines = 4)
    }
}

/** What's in a dialog when it may not fit. */
@Composable
fun Choices(content: @Composable () -> Unit) {
    Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) { content() }
}

@Composable
fun RadioLine(label: String, selected: Boolean, onClick: () -> Unit) {
    if (LocalLook.current != null) return DeskRadio(label, selected, onClick, Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null, Modifier.padding(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun CheckLine(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    if (LocalLook.current != null) return DeskCheck(label, checked, onChange, Modifier.fillMaxWidth(), enabled = enabled)
    Row(Modifier.fillMaxWidth().clickable(enabled) { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null, Modifier.padding(8.dp), enabled)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A setting that's on or off. [inset]: with the margins of a settings screen. */
@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, inset: Boolean = true, onChange: (Boolean) -> Unit) {
    if (LocalLook.current != null) return DeskCheck(title, checked, onChange, Modifier.fillMaxWidth(), subtitle)
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = if (inset) 20.dp else 0.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.padding(start = 16.dp)) { Switch(checked, onChange) }
    }
}

/** One of a few, side by side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> OptionChips(options: List<Pair<T, String>>, value: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    if (LocalLook.current != null) return Choice(options, value, modifier.padding(vertical = 4.dp), onPick)
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, text) -> FilterChip(v == value, { onPick(v) }, { Text(text) }) }
    }
}

/** One of a list, for when it's too long to show whole. */
@Composable
fun PickOne(options: List<String>, current: Int, modifier: Modifier = Modifier, label: String? = null, onPick: (Int) -> Unit) {
    val l = LocalLook.current
    if (l != null) return Column(modifier) {
        if (label != null) Say(label, l.text(color = l.muted), Modifier.padding(top = 6.dp, bottom = 4.dp))
        Combo(options, current, Modifier.fillMaxWidth(), onPick)
    }
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            options.getOrElse(current) { "" }, {}, Modifier.fillMaxWidth(), readOnly = true, singleLine = true, label = label?.let { { Text(it) } },
            trailingIcon = { Icon(Icons.Rounded.ExpandMore, null) },
        )
        // the field would keep the tap to itself
        Box(Modifier.matchParentSize().clickable { open = true })
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> DropdownMenuItem({ Text(o, fontWeight = if (i == current) FontWeight.SemiBold else null) }, { open = false; onPick(i) }) }
        }
    }
}
