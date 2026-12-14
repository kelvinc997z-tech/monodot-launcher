package com.monodot.launcher.ui

import android.graphics.Rect
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.AppEntry
import com.monodot.launcher.IconStyle
import kotlin.math.roundToInt

/** An app's icon in the launcher style: its themed glyph on a dark disc, or a fallback. */
@Composable
fun AppIcon(app: AppEntry, style: IconStyle, size: Dp, modifier: Modifier = Modifier) {
    val mono = app.mono
    when {
        mono != null -> Box(
            modifier.size(size).clip(CircleShape).background(Mono.IconDisc),
            contentAlignment = Alignment.Center,
        ) {
            Image(bitmap = mono, contentDescription = null, modifier = Modifier.fillMaxSize())
        }
        style == IconStyle.GREYSCALE -> Image(
            bitmap = app.grey,
            contentDescription = null,
            modifier = modifier.size(size),
        )
        else -> LetterIcon(app.label, size, modifier)
    }
}

@Composable
fun LetterIcon(label: String, size: Dp, modifier: Modifier = Modifier) {
    val ch = label.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() ?: '?'
    Box(
        modifier.size(size).clip(CircleShape).background(Mono.IconDisc),
        contentAlignment = Alignment.Center,
    ) {
        if (DotFont.has(ch)) {
            DotMatrixText(ch.toString(), dotPitch = size / 14f, color = Mono.White)
        } else {
            val fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }
            Text(ch.toString(), color = Mono.White, fontSize = fontSize)
        }
    }
}

/**
 * A tappable app: icon plus label. Pressing shrinks the icon with a springy bounce; a long press
 * opens [menu]. [onClick] receives the icon's bounds so the app can open out of it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppTile(
    app: AppEntry,
    iconStyle: IconStyle,
    onClick: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 54.dp,
    menu: @Composable ColumnScope.(iconBounds: Rect?, dismiss: () -> Unit) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed || menuOpen) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    val iconCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun iconBounds(): Rect? {
        val c = iconCoords[0]?.takeIf { it.isAttached } ?: return null
        val b = c.boundsInRoot()
        return Rect(b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt())
    }

    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { onClick(iconBounds()) },
                    onLongClick = { menuOpen = true },
                )
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(
                app = app,
                style = iconStyle,
                size = iconSize,
                modifier = Modifier
                    .onGloballyPositioned { iconCoords[0] = it }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            )
            Spacer(Modifier.height(7.dp))
            Text(
                text = app.label,
                color = Mono.White.copy(alpha = 0.86f),
                fontSize = 12.sp,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            offset = DpOffset(8.dp, (-8).dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = Mono.Grey2,
        ) {
            menu(iconBounds()) { menuOpen = false }
        }
    }
}

@Composable
fun MenuItem(text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = Mono.White, fontSize = 15.sp) },
        onClick = onClick,
    )
}
