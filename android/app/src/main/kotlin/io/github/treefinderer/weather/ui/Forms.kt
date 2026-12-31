package io.github.treefinderer.weather.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R

/** Asks before something that can't be taken back. Focus starts on [cancel], and Back or a tap outside cancels. */
@Composable
fun ConfirmDialog(title: String, text: String?, cancel: String, confirm: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val first = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = text?.let { { Text(it, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyLarge) } },
        dismissButton = {
            TextAction(cancel, onCancel, Modifier.focusRequester(first).focusProperties { canFocus = true })
            LaunchedEffect(Unit) { first.requestFocus() }
        },
        confirmButton = { TextAction(confirm, onConfirm, color = MaterialTheme.colorScheme.error) },
    )
}

/** A dropdown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Choice(label: String, value: String, options: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme.surface
    ExposedDropdownMenuBox(open, { open = it && enabled }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = MaterialTheme.shapes.small,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = surface, unfocusedContainerColor = surface, disabledContainerColor = surface),
            modifier = modifier.fillMaxWidth().focusRing(MaterialTheme.shapes.small).menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
        )
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { (name, choose) ->
                DropdownMenuItem(
                    text = { Text(name, style = MaterialTheme.typography.bodyLarge) },
                    onClick = { open = false; choose() },
                    modifier = Modifier.focusRing(RectangleShape, inside = true),
                )
            }
        }
    }
}

/** Looks like a dropdown, and opens a screen. */
@Composable
fun FieldButton(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else DISABLED)
            .focusRing(shape)
            .background(colors.surface, shape)
            .border(1.dp, colors.outline, shape)
            .clip(shape)
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = colors.onSurfaceVariant)
    }
}

/** A row that is on or off. The whole row is the control. */
@Composable
fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    ToggleRow(text, on, onChange, Role.Switch, modifier, enabled) { Switch(on, null, enabled = enabled) }

@Composable
fun CheckRow(text: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    ToggleRow(text, on, onChange, Role.Checkbox, modifier, enabled) { Checkbox(on, null, enabled = enabled) }

@Composable
private fun ToggleRow(text: String, on: Boolean, onChange: (Boolean) -> Unit, role: Role, modifier: Modifier, enabled: Boolean, control: @Composable () -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
        .fillMaxWidth()
        .focusRing(RectangleShape, inside = true)
        .toggleable(on, enabled, role, onValueChange = onChange)
        .heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp),
) {
    Text(text, Modifier.weight(1f).padding(end = 12.dp).alpha(if (enabled) 1f else DISABLED), style = MaterialTheme.typography.bodyLarge)
    control()
}
