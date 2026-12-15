package com.monodot.launcher.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    var allOpen by remember { mutableStateOf(false) }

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
    val importer = rememberLauncherForActivityResult(OpenInFolder()) { uri ->
        if (uri != null) scope.launch {
            val preset = withContext(Dispatchers.IO) { Presets.import(context, uri) }
            if (preset == null) toast("That file isn't a Monodot preset") else incoming = preset
        }
    }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    Column {
        Text(
            "A preset keeps your whole setup: the home screen, every widget and its settings, icons, names, wallpaper choices and all settings. Loading one replaces your current setup and restarts Monodot.",
            color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
        )
        ActionRow("Save current setup", if (Presets.usesFolder) "Save it as a file under a name" else "Keep it here under a name") { if (!busy) naming = true }
        if (!Presets.usesFolder) ActionRow("Export to a file", "For a backup, or another phone") {
            exporter.launch("monodot-preset-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(Date())}.json")
        }
        ActionRow("Import from a file", "Load a preset file from your phone") {
            importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*"))
        }
        Text("Saved presets", color = p.fg2, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 18.dp))
        if (Presets.usesFolder) Text(
            "Saved in ${Presets.FOLDER}", color = p.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 8.dp),
        ) else Spacer(Modifier.height(6.dp))
        if (saved.isEmpty()) {
            Text("No saved presets yet", color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
        } else {
            saved.take(3).forEach { s -> ActionRow(s.name, fmt.format(Date(s.savedAt))) { if (!busy) picked = s } }
            if (saved.size > 3) ActionRow("See all", tr("%d presets").format(saved.size)) { allOpen = true }
        }
    }

    if (allOpen) AllPresets(saved, fmt, onClose = { allOpen = false }) { if (!busy) picked = it }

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
                        val ok = withContext(Dispatchers.IO) { Presets.save(context, name) }
                        busy = false
                        version++
                        toast(if (!ok) "Couldn't save the preset" else if (Presets.usesFolder) "Preset saved to Documents/Monodot" else "Preset saved")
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
                        val preset = withContext(Dispatchers.IO) { Presets.read(context, s) }
                        if (preset == null) toast("Couldn't load that preset") else load(preset)
                    }
                }) { Text("Load", color = p.fg) }
            },
            dismissButton = {
                TextButton({ Presets.delete(context, s); picked = null; version++ }) { Text("Delete", color = p.accent) }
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
                    load(preset)
                }) { Text("Load", color = p.fg) }
            },
            dismissButton = { TextButton({ incoming = null }) { Text("Cancel", color = p.fg2) } },
        )
    }
}

/** Every saved preset, on a page of its own. */
@Composable
private fun AllPresets(saved: List<Presets.Saved>, fmt: DateFormat, onClose: () -> Unit, onPick: (Presets.Saved) -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            shown,
            enter = slideInHorizontally(tween(280)) { it / 3 } + fadeIn(tween(220)),
        ) {
            Column(Modifier.fillMaxSize().background(p.bg)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(p.card).clickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) { Text("‹", color = p.fg, fontSize = 24.sp) }
                    Spacer(Modifier.width(14.dp))
                    Text("Saved presets", color = p.fg, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    if (Presets.usesFolder) item {
                        Text(
                            "Saved in ${Presets.FOLDER}", color = p.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                        )
                    }
                    items(saved, key = { (it.uri ?: it.file).toString() }) { s ->
                        ActionRow(s.name, fmt.format(Date(s.savedAt))) { onPick(s) }
                    }
                }
            }
        }
    }
}

/** Opens the file picker in Documents/Monodot where the picker allows it. */
private class OpenInFolder : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: android.content.Context, input: Array<String>): android.content.Intent =
        super.createIntent(context, input).apply {
            if (android.os.Build.VERSION.SDK_INT >= 26) putExtra(
                android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                android.net.Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments%2FMonodot"),
            )
        }
}
