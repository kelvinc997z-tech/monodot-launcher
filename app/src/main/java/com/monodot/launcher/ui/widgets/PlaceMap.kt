package com.monodot.launcher.ui.widgets

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.monodot.launcher.ui.Text
import com.monodot.launcher.ui.tr
import com.monodot.launcher.ui.I18n
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.ui.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.tan

/** OpenStreetMap tiles, kept in memory and on disk so the same area isn't downloaded twice. */
private object MapTiles {
    private val mem = LruCache<String, ImageBitmap>(40)

    suspend fun load(context: Context, z: Int, x: Int, y: Int): ImageBitmap? {
        val key = "$z-$x-$y"
        mem.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "map-tiles").apply { mkdirs() }
                val file = File(dir, "$key.png")
                val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < 14L * 24 * 3600_000
                if (!fresh) {
                    val c = URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 8000
                    c.setRequestProperty("User-Agent", "Monodot-Launcher/2.7 (Android home screen app)")
                    try {
                        if (c.responseCode != 200) error("tile ${c.responseCode}")
                        val bytes = c.inputStream.readBytes()
                        val tmp = File(dir, "$key.tmp"); tmp.writeBytes(bytes); tmp.renameTo(file)
                    } finally { c.disconnect() }
                }
                BitmapFactory.decodeFile(file.path)?.asImageBitmap()
            }.getOrNull()?.also { mem.put(key, it) }
        }
    }
}

/** A small grey map with a dot on the place, so you can see it's the right one. Plus and minus zoom. */
@Composable
fun PlaceMap(lat: Double, lon: Double, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    var zoom by remember(lat, lon) { mutableIntStateOf(11) }
    val tiles = remember { mutableStateMapOf<String, ImageBitmap>() }
    val grey = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }

    BoxWithConstraints(modifier.clip(RoundedCornerShape(20.dp)).background(p.cardHigh)) {
        val tilePx = with(density) { 128.dp.toPx() }
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val n = 1 shl zoom
        // Where the place sits, counted in tiles.
        val wx = (lon + 180.0) / 360.0 * n
        val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        val wy = (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * n
        val need = remember(zoom, lat, lon, wPx, hPx) {
            val x0 = floor(wx - wPx / 2 / tilePx).toInt(); val x1 = floor(wx + wPx / 2 / tilePx).toInt()
            val y0 = floor(wy - hPx / 2 / tilePx).toInt().coerceAtLeast(0); val y1 = floor(wy + hPx / 2 / tilePx).toInt().coerceAtMost(n - 1)
            buildList { for (ty in y0..y1) for (tx in x0..x1) add(tx to ty) }
        }
        LaunchedEffect(need) {
            need.forEach { (tx, ty) ->
                val key = "$zoom-$tx-$ty"
                if (key !in tiles) launch {
                    MapTiles.load(context, zoom, ((tx % n) + n) % n, ty)?.let { tiles[key] = it }
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            need.forEach { (tx, ty) ->
                val img = tiles["$zoom-$tx-$ty"] ?: return@forEach
                val left = ((tx - wx) * tilePx + wPx / 2).roundToInt()
                val top = ((ty - wy) * tilePx + hPx / 2).roundToInt()
                drawImage(
                    img, dstOffset = IntOffset(left, top),
                    dstSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1),
                    colorFilter = grey,
                )
            }
            val c = Offset(wPx / 2, hPx / 2)
            drawCircle(p.accent.copy(alpha = 0.22f), 22.dp.toPx(), c)
            drawCircle(Color.White, 8.dp.toPx(), c)
            drawCircle(p.accent, 6.dp.toPx(), c)
            drawCircle(Color.Black.copy(alpha = 0.35f), 8.dp.toPx(), c, style = Stroke(1.dp.toPx()))
        }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            ZoomButton("+") { zoom = (zoom + 1).coerceAtMost(16) }
            Box(Modifier.size(6.dp))
            ZoomButton("−") { zoom = (zoom - 1).coerceAtLeast(3) }
        }
        Text(
            "© OpenStreetMap",
            color = Color.Black.copy(alpha = 0.7f), fontSize = 9.sp,
            modifier = Modifier.align(Alignment.BottomEnd)
                .background(Color.White.copy(alpha = 0.7f), RoundedCornerShape(topStart = 8.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ZoomButton(label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(p.card).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = p.fg, fontSize = 18.sp) }
}
