package com.monodot.launcher.ui

import android.graphics.Rect
import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.composed
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Rect as CRect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.data.AppEntry
import com.monodot.launcher.data.IconShape
import com.monodot.launcher.data.IconStyle
import com.monodot.launcher.data.LabelFont

fun IconShape.shape(): Shape? = when (this) {
    IconShape.CIRCLE -> CircleShape
    IconShape.SQUIRCLE -> RoundedCornerShape(36)
    IconShape.ROUNDED -> RoundedCornerShape(22)
    IconShape.NONE -> null
}

private val greyscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** One app icon, drawn in the chosen style: dot matrix, simple glyph, full colour or greyscale. */
@Composable
fun AppIcon(app: AppEntry, style: IconStyle, shape: IconShape, size: Dp, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val original = style == IconStyle.ORIGINAL || style == IconStyle.GREYSCALE || app.keepsOriginal
    val disc = if (original) null else shape.shape()
    Box(
        modifier
            .size(size)
            .then(if (disc != null) Modifier.clip(disc).background(p.card) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val inner = when {
            original -> 1f
            style == IconStyle.GLYPH -> if (disc != null) 0.86f else 1.05f
            else -> if (disc != null) 0.80f else 1f
        }
        Image(
            bitmap = app.icon,
            contentDescription = null,
            modifier = Modifier.size(size * inner),
            colorFilter = when {
                style == IconStyle.GREYSCALE && !app.source.fixed -> greyscale
                app.tintable -> ColorFilter.tint(p.icon)
                else -> null
            },
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** A label under an icon, in the chosen label font. */
@Composable
fun AppLabel(
    text: String, font: LabelFont, sizeSp: Float, modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Center, lines: Int = 1, spill: Dp = 0.dp,
) {
    val p = LocalPalette.current
    if (font == LabelFont.DOTS) {
        val wide = remember(text) { text.any(DotFont::isWide) }
        // Where room is short (a widget right below), the whole name gets evenly smaller instead of one line being squashed.
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier,
            contentAlignment = if (align == TextAlign.Start) Alignment.TopStart else Alignment.TopCenter,
        ) {
            val basePitch = (sizeSp / 9f).coerceIn(1.1f, 2.4f)
            // Under an icon the name has a fixed width; in a list row it may use the whole row.
            val fullCols = if (align == TextAlign.Start && constraints.hasBoundedWidth)
                (maxWidth.value / (if (wide) basePitch * 0.72f else basePitch)).toInt().coerceAtLeast(20) else 0
            val cols = if (fullCols > 0) fullCols else if (wide) 82 else 58
            // A single long word ("Authenticator") gets finer dots rather than being cut in the middle.
            val shrink = remember(text, lines, cols) {
                val longest = DotFont.sanitize(text).split(' ').maxOfOrNull { DotFont.layout(it).columns } ?: 0
                if (wide || (lines <= 1 && fullCols == 0)) 1f
                else if (longest > cols) (cols.toFloat() / longest).coerceAtLeast(0.7f) else 1f
            }
            val pitch = basePitch * shrink
            // CJK uses a finer, taller grid so each character keeps its strokes; about 1.7x the height of capitals.
            val dot = if (wide) pitch * 0.72f else pitch
            val rows = remember(text, lines, shrink, cols) { dotLines(DotFont.sanitize(text), (cols / shrink).toInt(), if (fullCols > 0) maxOf(lines, 2) else lines) }
            // Where room is short, the lines first sit closer together and may use the gap above the widget;
            // only then does the name get a touch smaller, never by much.
            val bounded = constraints.hasBoundedHeight
            val room = maxHeight.value + spill.value
            val dotsTall = rows.sumOf { DotFont.layout(it).rows.toDouble() }.toFloat() * dot
            val lineGap = if (bounded && dotsTall + (rows.size - 1) * pitch * 2 > room) pitch else pitch * 2
            val need = dotsTall + (rows.size - 1) * lineGap
            val k = if (bounded && need > 0) (room / need).coerceIn(0.85f, 1f) else 1f
            Column(
                Modifier.wrapContentHeight(Alignment.Top, unbounded = true),
                horizontalAlignment = if (align == TextAlign.Start) Alignment.Start else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy((lineGap * k).dp),
            ) {
                rows.forEach { DotMatrixText(it, dotPitch = (dot * k).dp, color = LocalLabelColor.current ?: p.fg) }
            }
        }
    } else {
        val family = font.family()
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
            val room = constraints.maxWidth
            // Lines only break between words. When one word is wider than the room ("Calculator"),
            // the text gets a little smaller so the word stays whole, instead of "Calculato / r".
            val fitted = remember(text, sizeSp, room, family, lines) {
                val words = text.split(' ', '\u00A0').filter { it.isNotEmpty() }
                if (lines <= 1 || room == androidx.compose.ui.unit.Constraints.Infinity || words.isEmpty() || text.any(DotFont::isWide)) sizeSp
                else {
                    fun widest(sz: Float) = words.maxOf { w ->
                        measurer.measure(
                            w, androidx.compose.ui.text.TextStyle(fontSize = sz.sp, fontFamily = family),
                            maxLines = 1, softWrap = false,
                        ).size.width
                    }
                    var s = sizeSp
                    while (s > sizeSp * 0.7f && widest(s) > room) s -= 0.5f
                    s
                }
            }
            androidx.compose.material3.Text(
                text, modifier = Modifier.fillMaxWidth(), color = LocalLabelColor.current ?: p.fg, fontSize = fitted.sp, maxLines = lines,
                lineHeight = (fitted * 1.15f).sp,
                overflow = TextOverflow.Ellipsis, textAlign = align, fontFamily = family,
            )
        }
    }
}

/** Splits a dot label into up to [lines] lines of at most [maxCols] dots, breaking between words where it can. */
private fun dotLines(text: String, maxCols: Int, lines: Int): List<String> {
    val out = ArrayList<String>()
    var rest = text.trim()
    while (rest.isNotEmpty() && out.size < lines) {
        if (DotFont.layout(rest).columns <= maxCols) { out += rest; break }
        val last = out.size == lines - 1
        val fitted = DotFont.fit(rest, maxCols)
        val cut = if (!last) fitted.lastIndexOf(' ').takeIf { it > 0 } ?: fitted.length else fitted.length
        out += rest.take(cut).trim()
        rest = rest.drop(cut).trim()
    }
    return out.ifEmpty { listOf("") }
}

/** Screen bounds of a composable, for the "open from icon" animation. */
fun CRect.toScreen(view: View): Rect {
    val loc = IntArray(2)
    view.getLocationOnScreen(loc)
    return Rect(loc[0] + left.toInt(), loc[1] + top.toInt(), loc[0] + right.toInt(), loc[1] + bottom.toInt())
}

/** Text colour for app names where it was chosen (the drawer); null follows the theme. */
val LocalLabelColor = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.graphics.Color?> { null }

/** Apps installed lately, which wear a small NEW over their icon until they have been opened twice. */
val LocalNewApps = androidx.compose.runtime.compositionLocalOf<Set<String>> { emptySet() }

/** The small NEW over a new app's icon, in dots. It takes no room, so the icon stays where it was. */
@Composable
fun NewMark(modifier: Modifier = Modifier) {
    val ink = LocalLabelColor.current ?: LocalPalette.current.fg
    DotMatrixText("NEW", modifier, dotPitch = 1.5.dp, color = ink)
}

/** A tappable app with a long-press menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppTile(
    app: AppEntry,
    iconSize: Dp,
    style: IconStyle,
    shape: IconShape,
    showLabel: Boolean,
    labelFont: LabelFont,
    labelSize: Float,
    onOpen: (View, Rect) -> Unit,
    labelLines: Int = 1,
    labelHeight: Dp? = null,
    labelSpill: Dp = 0.dp,
    modifier: Modifier = Modifier,
    // On the home screen the hold is handled outside the tile (pick up, then menu), so the tile only taps.
    longPress: Boolean = true,
    menuOpen: Boolean? = null,
    onMenuDismiss: () -> Unit = {},
    dragOut: AppDragState? = null,
    dragFolder: Long? = null,
    spotKey: String? = null,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var ownMenu by remember { mutableStateOf(false) }
    // A finger on an icon is the first sign an app is about to open: get accessibility out of the way now.
    androidx.compose.runtime.LaunchedEffect(pressed) { if (pressed) com.monodot.launcher.system.AccessPause.pressHook?.invoke() }
    val menuShown = menuOpen ?: ownMenu
    val closeMenu = { if (menuOpen != null) onMenuDismiss() else ownMenu = false }
    val scale = animateFloatAsState(
        if (pressed || menuShown) 0.86f else 1f,
        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    // Kept outside Compose state: it changes on every scroll frame and is only needed at tap time.
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun bounds(): CRect = coords[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: CRect.Zero
    val tap = remember { TapTrack() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .then(
                    if (dragOut != null && longPress) Modifier.drawerItemGestures(
                        app, dragOut, source,
                        onTap = { onOpen(view, bounds().toScreen(view)) },
                        onHeld = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); ownMenu = true },
                        onMenu = { ownMenu = true },
                        onDragOut = { ownMenu = false },
                        folder = dragFolder,
                    ) else Modifier.trackTap(tap).combinedClickable(
                        interactionSource = source,
                        indication = null,
                        onClick = { if (tap.allows()) onOpen(view, bounds().toScreen(view)) },
                        onLongClick = if (!longPress) null else ({
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            ownMenu = true
                        }),
                    ),
                )
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(contentAlignment = Alignment.TopCenter) {
                AppIcon(
                    app, style, shape, iconSize,
                    Modifier
                        .graphicsLayer { val k = scale.value; scaleX = k; scaleY = k }
                        .onPlaced { coords[0] = it; if (spotKey != null) IconSpots.map[spotKey] = it },
                )
                if (app.key in LocalNewApps.current) {
                    NewMark(Modifier.layout { m, c ->
                        // Sits just above the icon without taking any room.
                        val pl = m.measure(c.copy(minWidth = 0, minHeight = 0))
                        layout(0, 0) { pl.place(-pl.width / 2, -pl.height - 3.dp.roundToPx()) }
                    }.align(Alignment.TopCenter))
                }
            }
            if (showLabel) {
                Spacer(Modifier.height(6.dp))
                AppLabel(
                    app.label, labelFont, labelSize,
                    if (labelLines > 1) (if (labelHeight != null) Modifier.fillMaxWidth().heightIn(min = labelHeight) else Modifier.fillMaxWidth()) else Modifier.size(width = iconSize + 18.dp, height = (labelSize + 6).dp),
                    lines = labelLines, spill = labelSpill,
                )
            }
        }
        MonoMenu(menuShown, closeMenu) { menu { closeMenu() } }
    }
}

@Composable
fun MonoMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = p.cardHigh,
        content = content,
    )
}

@Composable
fun MenuItem(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    DropdownMenuItem(
        text = { Text(text, color = if (danger) p.accent else p.fg, fontSize = 15.sp) },
        onClick = onClick,
    )
}

/** Fills the parent; used as a box helper. */
fun Modifier.fill() = this.fillMaxSize()

/** combinedClickable without a ripple, kept in one place. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: () -> Unit): Modifier = composed {
    val tap = remember { TapTrack() }
    this.trackTap(tap).combinedClickable(onClick = { if (tap.allows()) onClick() }, onLongClick = onLongClick)
}
