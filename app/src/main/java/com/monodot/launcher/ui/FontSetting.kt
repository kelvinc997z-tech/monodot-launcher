package com.monodot.launcher.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val FONT_TYPES = arrayOf(
    "font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf",
    "application/font-sfnt", "application/vnd.ms-opentype", "application/octet-stream", "*/*",
)

/** A font choice plus a way to import your own .ttf or .otf file for [slot]. */
@Composable
fun FontSetting(title: String, options: List<Pair<String, String>>, selected: String, slot: String, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var has by remember { mutableStateOf(Fonts.hasCustom(context, slot)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { Fonts.import(context, uri, slot) }
            if (ok) { has = true; onSelect(FontChoice.CUSTOM.name) }
            Toast.makeText(context, tr(if (ok) "Font imported" else "That file isn't a font Android can use"), Toast.LENGTH_SHORT).show()
        }
    }
    ChoiceRow(title, options, selected) { key ->
        if (key == FontChoice.CUSTOM.name && !has) runCatching { pick.launch(FONT_TYPES) } else onSelect(key)
    }
    ActionRow(if (has) "Replace your font" else "Import a font file", "A .ttf or .otf file, used when you pick Your font") {
        runCatching { pick.launch(FONT_TYPES) }
    }
}
