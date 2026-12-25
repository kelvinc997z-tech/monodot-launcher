package com.monodot.launcher.ui.widgets

import com.monodot.launcher.ui.statusSafe
import com.monodot.launcher.ui.navSafe
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.monodot.launcher.ui.LocalDotShape
import com.monodot.launcher.ui.LocalPalette
import com.monodot.launcher.ui.Text
import com.monodot.launcher.ui.drawDot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val TICK = listOf(
    ".........", "........#", ".......##", "#.....##.", "##...##..", ".##.##...", "..###....", "...#.....", ".........",
)

/**
 * Lets you choose which part of a picture the dot picture shows, before anything changes on home:
 * drag to move, pinch to zoom, with the dots shown live underneath. The check applies it, the cross leaves things as they were.
 */
@Composable
fun PixelCropDialog(
    path: String,
    w: Int,
    h: Int,
    round: Boolean,
    density: Int,
    mono: Boolean,
    start: PixelArt.Crop?,
    onDone: (PixelArt.Crop) -> Unit,
    onCancel: () -> Unit,
) {
    val p = LocalPalette.current
    val shape = LocalDotShape.current
    val scope = rememberCoroutineScope()
    val bmp by produceState<Bitmap?>(null, path) { value = withContext(Dispatchers.IO) { loadPreview(path) } }
    var cx by remember { mutableFloatStateOf(start?.cx ?: 0.5f) }
    var cy by remember { mutableFloatStateOf(start?.cy ?: 0.5f) }
    var zoom by remember { mutableFloatStateOf(start?.zoom ?: 1f) }
    // The widget's own proportions, so the frame matches what home will show.
    val aspect = if (round) 1f else w.toFloat() / h.toFloat()
    // The same grid the widget itself uses: [density] dots along the short side of each cell, so the preview
    // covers exactly the frame with the same framing.
    val cols = (w * density).coerceAtLeast(4)
    val rows = if (round) cols else (h * density).coerceAtLeast(4)
    var dots by remember { mutableStateOf<IntArray?>(null) }
    LaunchedEffect(bmp) {
        val b = bmp ?: return@LaunchedEffect
        // Live while you drag: each new position waits for the one being worked out, never cancels it.
        snapshotFlow { PixelArt.Crop(cx, cy, zoom) }.conflate().collect { c ->
            dots = withContext(Dispatchers.Default) { PixelArt.dotsFrom(b, cols, rows, c) }
        }
    }
    // Swapped: the big frame shows the dots and the small preview shows the picture. Moving and zooming work in both.
    var swapped by remember { mutableStateOf(false) }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF060606))) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusSafe).windowInsetsPadding(WindowInsets.navSafe)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundButton(filled = false, onClick = onCancel) {
                        Canvas(Modifier.size(14.dp)) {
                            val s = 1.8.dp.toPx()
                            drawLine(Color.White, Offset.Zero, Offset(size.width, size.height), s, StrokeCap.Round)
                            drawLine(Color.White, Offset(size.width, 0f), Offset(0f, size.height), s, StrokeCap.Round)
                        }
                    }
                    Text(
                        "Adjust picture", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    RoundButton(filled = true, onClick = { onDone(clamped(bmp, aspect, cx, cy, zoom)) }) {
                        DotSprite(TICK, Color.Black, Modifier.size(18.dp))
                    }
                }
                // The picture under the frame.
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .pointerInput(bmp, aspect) {
                            val b = bmp ?: return@pointerInput
                            detectTransformGestures { centroid, pan, gz, _ ->
                                val fw = min(size.width * 0.92f, size.height * 0.92f * aspect)
                                val fh = fw / aspect
                                val fc = Offset(size.width / 2f, size.height / 2f)
                                val base = max(fw / b.width, fh / b.height)
                                val sd = base * zoom
                                val nz = (zoom * gz).coerceIn(1f, 6f)
                                val sd2 = base * nz
                                // Keep the point under the fingers where it is while zooming, then follow the drag.
                                val ux = cx + (centroid.x - fc.x) / (b.width * sd)
                                val uy = cy + (centroid.y - fc.y) / (b.height * sd)
                                var ncx = ux - (centroid.x - fc.x) / (b.width * sd2) - pan.x / (b.width * sd2)
                                var ncy = uy - (centroid.y - fc.y) / (b.height * sd2) - pan.y / (b.height * sd2)
                                val hx = fw / (2f * b.width * sd2)
                                val hy = fh / (2f * b.height * sd2)
                                ncx = if (hx >= 0.5f) 0.5f else ncx.coerceIn(hx, 1f - hx)
                                ncy = if (hy >= 0.5f) 0.5f else ncy.coerceIn(hy, 1f - hy)
                                zoom = nz; cx = ncx; cy = ncy
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val img = remember(bmp) { bmp?.asImageBitmap() }
                    Canvas(Modifier.fillMaxSize()) {
                        val a = appear.value
                        val fw = min(size.width * 0.92f, size.height * 0.92f * aspect)
                        val fh = fw / aspect
                        val frame = Rect(Offset((size.width - fw) / 2f, (size.height - fh) / 2f), Size(fw, fh))
                        val b = bmp
                        if (swapped) {
                            drawRect(Color(0xFF141414), frame.topLeft, frame.size)
                            dots?.let { drawDotGrid(it, cols, rows, round, mono, shape, frame, a) }
                        } else if (img != null && b != null) {
                            val t = PixelArt.cropTransform(fw, fh, b.width.toFloat(), b.height.toFloat(), PixelArt.Crop(cx, cy, zoom))
                            drawImage(
                                img,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(b.width, b.height),
                                dstOffset = IntOffset((frame.left + t[1]).roundToInt(), (frame.top + t[2]).roundToInt()),
                                dstSize = IntSize((b.width * t[0]).roundToInt(), (b.height * t[0]).roundToInt()),
                                alpha = a,
                            )
                        }
                        // Dim everything outside the frame, in the widget's own shape.
                        val corner = if (round) fw / 2f else min(fw * 28f / (w * 95f), min(fw, fh) / 2f)
                        val hole = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(Offset.Zero, size))
                            addRoundRect(RoundRect(frame, CornerRadius(corner)))
                        }
                        drawPath(hole, Color.Black.copy(alpha = 0.66f))
                        val ring = Path().apply { addRoundRect(RoundRect(frame, CornerRadius(corner))) }
                        drawPath(ring, Color.White.copy(alpha = 0.9f * a), style = Stroke(1.5.dp.toPx()))
                        // Thirds, to help line things up.
                        val g = Color.White.copy(alpha = 0.18f * a)
                        for (i in 1..2) {
                            drawLine(g, Offset(frame.left + fw * i / 3f, frame.top), Offset(frame.left + fw * i / 3f, frame.bottom), 1.dp.toPx())
                            drawLine(g, Offset(frame.left, frame.top + fh * i / 3f), Offset(frame.right, frame.top + fh * i / 3f), 1.dp.toPx())
                        }
                    }
                }
                // How it will look in dots, with the buttons beside it.
                Column(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 96.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Drag to move, pinch to zoom", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        val ph = 84.dp
                        val pw = (ph.value * (cols.toFloat() / rows)).coerceAtMost(180f).dp
                        val img = remember(bmp) { bmp?.asImageBitmap() }
                        Canvas(
                            Modifier
                                .size(pw, pw * (rows.toFloat() / cols))
                                .clip(if (round) CircleShape else RoundedCornerShape(18.dp))
                                .background(Color(0xFF141414)),
                        ) {
                            val area = Rect(Offset.Zero, size)
                            val b = bmp
                            if (swapped) {
                                if (img != null && b != null) {
                                    val t = PixelArt.cropTransform(size.width, size.height, b.width.toFloat(), b.height.toFloat(), PixelArt.Crop(cx, cy, zoom))
                                    drawImage(
                                        img,
                                        srcOffset = IntOffset.Zero,
                                        srcSize = IntSize(b.width, b.height),
                                        dstOffset = IntOffset(t[1].roundToInt(), t[2].roundToInt()),
                                        dstSize = IntSize((b.width * t[0]).roundToInt(), (b.height * t[0]).roundToInt()),
                                    )
                                }
                            } else dots?.let { drawDotGrid(it, cols, rows, round, mono, shape, area, 1f) }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SmallPill(if (swapped) "Show picture" else "Swap preview") { swapped = !swapped }
                            SmallPill("Reset") { scope.launch { cx = 0.5f; cy = 0.5f; zoom = 1f } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallPill(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** The dots of the crop, drawn into [area]. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDotGrid(
    d: IntArray, cols: Int, rows: Int, round: Boolean, mono: Boolean, shape: com.monodot.launcher.data.DotShape, area: Rect, alpha: Float,
) {
    val pitch = min(area.width / cols, area.height / rows)
    val ox = area.left + (area.width - pitch * cols) / 2f
    val oy = area.top + (area.height - pitch * rows) / 2f
    val rad = pitch * 0.42f
    for (r in 0 until rows) for (c in 0 until cols) {
        val argb = d.getOrNull(r * cols + c) ?: continue
        val al = (argb ushr 24) / 255f
        if (al < 0.12f) continue
        val at = Offset(ox + c * pitch + pitch / 2f, oy + r * pitch + pitch / 2f)
        if (round) {
            val dx = at.x - area.center.x; val dy = at.y - area.center.y
            val lim = area.width / 2f - rad
            if (dx * dx + dy * dy > lim * lim) continue
        }
        if (mono) {
            val lum = (0.2126f * ((argb shr 16) and 0xFF) + 0.7152f * ((argb shr 8) and 0xFF) + 0.0722f * (argb and 0xFF)) / 255f
            if (lum < 0.08f) continue
            drawDot(shape, Color.White.copy(alpha = al * alpha), at, rad * (0.35f + 0.65f * lum))
        } else drawDot(shape, Color(argb).copy(alpha = Color(argb).alpha * alpha), at, rad)
    }
}

@Composable
private fun RoundButton(filled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (filled) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The crop as it is on screen, already kept inside the picture. */
private fun clamped(b: Bitmap?, aspect: Float, cx: Float, cy: Float, zoom: Float): PixelArt.Crop {
    if (b == null) return PixelArt.Crop(cx, cy, zoom)
    val fw = 1000f; val fh = fw / aspect
    val t = PixelArt.cropTransform(fw, fh, b.width.toFloat(), b.height.toFloat(), PixelArt.Crop(cx, cy, zoom))
    val ncx = (fw / 2f - t[1]) / (b.width * t[0])
    val ncy = (fh / 2f - t[2]) / (b.height * t[0])
    return PixelArt.Crop(ncx, ncy, zoom)
}

/** The picture at a size that's sharp on screen but quick to move around. GIFs show their first frame. */
private fun loadPreview(path: String): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 1400 && bounds.outHeight / (sample * 2) >= 1400) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()
