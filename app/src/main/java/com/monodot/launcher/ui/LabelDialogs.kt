package com.monodot.launcher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.AppEntry

/** Picks the text size of one app's name, showing the name at that size. [onSave] null goes back to the usual size. */
@Composable
fun TextSizeDialog(app: AppEntry, font: com.monodot.launcher.data.LabelFont, start: Float, resetLabel: String, onSave: (Float?) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var size by remember(app.key) { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        title = { Text("Text size", color = p.fg) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(96.dp).height(84.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalLabelColor provides null) {
                        AppLabel(app.label, font, size, Modifier.fillMaxWidth(), lines = 3)
                    }
                }
                androidx.compose.material3.Slider(
                    value = size, onValueChange = { size = it }, valueRange = 8f..20f, steps = 23,
                    colors = androidx.compose.material3.SliderDefaults.colors(
                        thumbColor = p.fg, activeTrackColor = p.fg, inactiveTrackColor = p.line,
                        activeTickColor = androidx.compose.ui.graphics.Color.Transparent, inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                )
                Text("${"%.1f".format(size).removeSuffix(".0")}", color = p.fg2, fontSize = 14.sp)
            }
        },
        confirmButton = { TextButton({ onSave(size); onDismiss() }) { Text("Save", color = p.fg) } },
        dismissButton = { TextButton({ onSave(null); onDismiss() }) { Text(resetLabel, color = p.fg2) } },
    )
}

/** Renames an app everywhere: home, folders and the drawer. */
@Composable
fun RenameDialog(vm: LauncherViewModel, app: AppEntry, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var text by remember(app.key) { mutableStateOf(app.label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        title = { Text("Rename", color = p.fg) },
        text = {
            OutlinedTextField(
                text, { text = it }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = p.fg, unfocusedBorderColor = p.line, focusedTextColor = p.fg,
                    unfocusedTextColor = p.fg, cursorColor = p.accent,
                ),
            )
        },
        confirmButton = { TextButton({ vm.rename(app, text); onDismiss() }) { Text("Save", color = p.fg) } },
        dismissButton = {
            TextButton({ vm.rename(app, null); onDismiss() }) { Text(tr("Reset to") + " \"${vm.originalLabel(app)}\"", color = p.fg2) }
        },
    )
}
