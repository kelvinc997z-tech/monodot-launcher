package com.monodot.launcher.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.Presets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

/** The Presets page: save the whole setup, load it back, or move it through a file. */
fun LazyListScope.presetItems(vm: LauncherViewModel) {
    item { PresetsPage(vm) }
}

@Composable
private fun PresetsPage(vm: LauncherViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val saved by produceState(emptyList<Presets.Saved>(), version) {
        value = withContext(Dispatchers.IO) { Presets.list(context) }
    }
    var naming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Presets.Saved?>(null) }
    // A preset read from a file, waiting for you to confirm loading it.
    var incoming by remember { mutableStateOf<JSONObject?>(null) }

    fun toast(msg: String) = Toast.makeText(context, tr(msg), Toast.LENGTH_SHORT).show()
    fun load(preset: JSONObject) {
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { Presets.apply(context, preset) }
            busy = false
            if (ok) Presets.restart(context) else toast("Couldn't load that preset")
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { Presets.export(context, uri) }
            toast(if (ok) "Preset exported" else "Couldn't export the preset")
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val preset = withContext(Dispatchers.IO) { Presets.import(context, uri) }
            if (preset == null) toast("That file isn't a Monodot preset") else incoming = preset
        }
    }

    Column {
        Text(
            "A preset keeps your whole setup: the home screen, every widget and its settings, icons, names, wallpaper choices and all settings. Loading one replaces your current setup and restarts Monodot.",
            color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
        )
        ActionRow("Save current setup", "Keep it here under a name") { if (!busy) naming = true }
        ActionRow("Export to a file", if (android.os.Build.VERSION.SDK_INT >= 29) "Saved in Documents/Monodot, for a backup or another phone" else "For a backup, or another phone") {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { Presets.exportToFolder(context) }
                    toast(if (ok) "Preset exported to Documents/Monodot" else "Couldn't export the preset")
                }
                return@ActionRow
            }
            exporter.launch("monodot-preset-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(Date())}.json")
        }
        ActionRow("Import from a file", "Load a preset you exported") { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) }
        if (saved.isNotEmpty()) {
            Text("Saved presets", color = p.fg2, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp))
            val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
            saved.forEach { s ->
                ActionRow(s.name, fmt.format(Date(s.savedAt))) { if (!busy) picked = s }
            }
        }
    }

    if (naming) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            containerColor = p.card,
            title = { Text("Save preset", color = p.fg) },
            text = {
                OutlinedTextField(
                    name, { name = it }, singleLine = true, placeholder = { Text("Name", color = p.fg3) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = p.fg, unfocusedBorderColor = p.line, focusedTextColor = p.fg,
                        unfocusedTextColor = p.fg, cursorColor = p.accent,
                    ),
                )
            },
            confirmButton = {
                TextButton({
                    naming = false
                    busy = true
                    scope.launch {
                        val (ok, copied) = withContext(Dispatchers.IO) { Presets.save(context, name) }
                        busy = false
                        version++
                        toast(if (!ok) "Couldn't save the preset" else if (copied) "Preset saved, with a copy in Documents/Monodot" else "Preset saved")
                    }
                }) { Text("Save", color = p.fg) }
            },
            dismissButton = { TextButton({ naming = false }) { Text("Cancel", color = p.fg2) } },
        )
    }

    picked?.let { s ->
        AlertDialog(
            onDismissRequest = { picked = null },
            containerColor = p.card,
            title = { Text(s.name, color = p.fg) },
            text = { Text("Load this preset? Your current setup is replaced and Monodot restarts.", color = p.fg2) },
            confirmButton = {
                TextButton({
                    picked = null
                    scope.launch {
                        val preset = withContext(Dispatchers.IO) { Presets.read(s) }
                        if (preset == null) toast("Couldn't load that preset") else load(preset)
                    }
                }) { Text("Load", color = p.fg) }
            },
            dismissButton = {
                TextButton({ Presets.delete(s); picked = null; version++ }) { Text("Delete", color = p.accent) }
            },
        )
    }

    incoming?.let { preset ->
        AlertDialog(
            onDismissRequest = { incoming = null },
            containerColor = p.card,
            title = { Text("Load preset", color = p.fg) },
            text = { Text("Load this preset? Your current setup is replaced and Monodot restarts.", color = p.fg2) },
            confirmButton = {
                TextButton({
                    incoming = null
                    scope.launch {
                        withContext(Dispatchers.IO) { Presets.keep(context, preset) }
                        load(preset)
                    }
                }) { Text("Load", color = p.fg) }
            },
            dismissButton = { TextButton({ incoming = null }) { Text("Cancel", color = p.fg2) } },
        )
    }
}
