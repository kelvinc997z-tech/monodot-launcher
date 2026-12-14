package com.monodot.launcher.ui

import android.graphics.drawable.Drawable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.monodot.launcher.data.AppEntry
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.icons.IconPack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Changes one app's icon: an icon from an installed icon pack, shown exactly as the pack draws it,
 * or your own picture, made into dots like the other icons. Reset puts the usual icon back.
 */
@Composable
fun ChangeIconDialog(vm: LauncherViewModel, app: AppEntry, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var packPkg by remember { mutableStateOf<String?>(null) }
    var packLabel by remember { mutableStateOf("") }
    val packs = remember { IconPack.installed(context) }
    // Restyle into dots, or keep the icon as it's drawn: per app, and it applies to whatever you pick next too.
    var restyle by remember { mutableStateOf(vm.customRestyled(app)) }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { vm.useIconPicture(app, uri, restyle); onDismiss() }
    }
    Dialog(onDismissRequest = { if (packPkg != null) packPkg = null else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(p.card)
                .padding(20.dp),
        ) {
            Text(if (packPkg == null) "Change icon" else packLabel, color = p.fg, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(app.label, color = p.fg3, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            val pkg = packPkg
            if (pkg == null) {
                Text("From an icon pack", color = p.fg2, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                if (packs.isEmpty()) {
                    Text("No icon packs installed", color = p.fg3, fontSize = 15.sp, modifier = Modifier.padding(4.dp, 8.dp))
                } else {
                    LazyColumn(Modifier.heightIn(max = 260.dp)) {
                        items(packs, key = { it.first }) { (id, label) ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .clickable { packLabel = label; packPkg = id }
                                    .padding(horizontal = 6.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(label, color = p.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                Text("›", color = p.fg3, fontSize = 20.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow("Restyle icon", restyle, "Turn this icon into dots like the rest. Off keeps it as drawn.") {
                    restyle = it
                    vm.setCustomRestyled(app, it)
                }
                Spacer(Modifier.height(12.dp))
                PillButton("Use a picture", Modifier.fillMaxWidth()) { pickPicture.launch("image/*") }
                if (vm.hasCustomIcon(app)) {
                    Spacer(Modifier.height(8.dp))
                    PillButton("Reset icon", Modifier.fillMaxWidth(), primary = false) { vm.setCustomIcon(app, null); onDismiss() }
                }
                Spacer(Modifier.height(8.dp))
                PillButton("Cancel", Modifier.fillMaxWidth(), primary = false) { onDismiss() }
            } else {
                PackIconGrid(pkg, app, onBack = { packPkg = null }) { name ->
                    vm.setCustomIcon(app, "pack:$pkg:$name" + if (restyle) "#dots" else "#raw")
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun PackIconGrid(pkg: String, app: AppEntry, onBack: () -> Unit, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val dpi = context.resources.displayMetrics.densityDpi
    var query by remember { mutableStateOf("") }
    // The pack and its icon list load off the main thread; the app's own match comes first.
    val loaded by produceState<Pair<IconPack, List<String>>?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            IconPack.load(context, pkg)?.let { pack ->
                val all = pack.iconNames()
                val mine = pack.nameFor(app.component)
                pack to (listOfNotNull(mine) + all.filter { it != mine })
            }
        }
    }
    OutlinedTextField(
        query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Search icons", color = p.fg3) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.fg, unfocusedBorderColor = p.line, focusedTextColor = p.fg,
            unfocusedTextColor = p.fg, cursorColor = p.accent,
        ),
    )
    Spacer(Modifier.height(10.dp))
    val data = loaded
    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 400.dp), contentAlignment = Alignment.Center) {
        when {
            data == null -> Text("Loading icons", color = p.fg3, fontSize = 14.sp)
            else -> {
                val q = query.trim().lowercase().replace(' ', '_')
                val names = if (q.isEmpty()) data.second else data.second.filter { it.lowercase().contains(q) }
                if (names.isEmpty()) Text("No icons match", color = p.fg3, fontSize = 14.sp)
                else LazyVerticalGrid(GridCells.Adaptive(64.dp), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(names, key = { it }) { name ->
                        PackIconCell(data.first, name, dpi) { onPick(name) }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    PillButton("Back", Modifier.fillMaxWidth(), primary = false) { onBack() }
}

@Composable
private fun PackIconCell(pack: IconPack, name: String, dpi: Int, onClick: () -> Unit) {
    val p = LocalPalette.current
    val img by produceState<ImageBitmap?>(null, pack, name) {
        value = withContext(Dispatchers.IO) { runCatching { pack.drawableNamed(name, dpi)?.let { toBitmap(it, 144) } }.getOrNull() }
    }
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(p.cardHigh).clickable(onClick = onClick).padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        img?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

private fun toBitmap(d: Drawable, size: Int): ImageBitmap {
    val b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    d.setBounds(0, 0, size, size)
    d.draw(c)
    return b.asImageBitmap()
}
