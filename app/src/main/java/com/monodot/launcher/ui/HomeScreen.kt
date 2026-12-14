package com.monodot.launcher.ui

import android.graphics.Rect
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.AppEntry
import com.monodot.launcher.IconStyle
import com.monodot.launcher.Prefs
import com.monodot.launcher.rememberBattery
import com.monodot.launcher.rememberNow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val COLUMNS = 4

@Composable
fun HomeScreen(
    pinned: List<AppEntry>,
    loaded: Boolean,
    prefs: Prefs,
    isDefaultHome: Boolean,
    introKey: Int,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onAppInfo: (AppEntry, Rect?) -> Unit,
    onUnpin: (AppEntry) -> Unit,
    onMove: (AppEntry, Int) -> Unit,
    onDrawerDrag: (fractionDelta: Float) -> Unit,
    onDrawerSettle: (velocityY: Float) -> Unit,
    onSwipeDown: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetDefault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drag by rememberUpdatedState(onDrawerDrag)
    val settle by rememberUpdatedState(onDrawerSettle)
    val swipeDown by rememberUpdatedState(onSwipeDown)
    val longPress by rememberUpdatedState(onOpenSettings)

    Column(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { longPress() }) }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking(); total = 0f },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        total += dy
                        // Only upward movement drives the drawer; it opens over ~45% of the screen.
                        if (total < 0f || dy < 0f) drag(-dy / (size.height * 0.45f))
                    },
                    onDragEnd = {
                        val v = tracker.calculateVelocity().y
                        if (total > 60.dp.toPx()) {
                            settle(1f)
                            swipeDown()
                        } else {
                            settle(v)
                        }
                    },
                    onDragCancel = { settle(0f) },
                )
            }
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(44.dp))
        Clock(dim = prefs.dimDots, introKey = introKey)
        Spacer(Modifier.height(16.dp))
        DateAndBattery(showBattery = prefs.showBattery, introKey = introKey)

        AnimatedVisibility(
            visible = !isDefaultHome,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            DefaultHomeBanner(onSetDefault)
        }

        Spacer(Modifier.weight(1f))

        if (loaded && pinned.isEmpty()) {
            Text(
                "Long-press an app in the drawer to add it here.",
                color = Mono.Text3,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            )
        }
        pinned.chunked(COLUMNS).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { app ->
                    val index = pinned.indexOf(app)
                    AppTile(
                        app = app,
                        iconStyle = prefs.iconStyle,
                        onClick = { bounds -> onLaunch(app, bounds) },
                        modifier = Modifier.weight(1f),
                    ) { bounds, dismiss ->
                        if (index > 0) MenuItem("Move left") { dismiss(); onMove(app, -1) }
                        if (index < pinned.lastIndex) MenuItem("Move right") { dismiss(); onMove(app, 1) }
                        MenuItem("Remove from home") { dismiss(); onUnpin(app) }
                        MenuItem("App info") { dismiss(); onAppInfo(app, bounds) }
                    }
                }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        DrawerHint(onOpenDrawer)
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun Clock(dim: Boolean, introKey: Int) {
    val context = LocalContext.current
    val now by rememberNow()
    val is24 = DateFormat.is24HourFormat(context)
    val minute = now / 60_000L
    val text = remember(minute, is24) {
        SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.US).format(Date(now))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // "00:00" is 25 dot columns wide; size the dots so it fills the width, up to a limit.
        val pitch = minOf(maxWidth / 25f, 15.dp)
        DotMatrixText(
            text = text,
            dotPitch = pitch,
            color = Mono.White,
            offColor = if (dim) Mono.White.copy(alpha = 0.07f) else Color.Transparent,
            dotRatio = 0.8f,
            animate = true,
            introKey = introKey,
            durationMillis = 750,
        )
    }
}

@Composable
private fun DateAndBattery(showBattery: Boolean, introKey: Int) {
    val now by rememberNow()
    val minute = now / 60_000L
    val date = remember(minute) {
        DotFont.sanitize(SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(now)))
    }
    val battery = if (showBattery) rememberBattery() else null
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DotMatrixText(date, dotPitch = 3.4.dp, color = Mono.Text2, animate = true, introKey = introKey)
        Spacer(Modifier.weight(1f))
        if (battery != null) {
            val low = battery.percent <= 15 && !battery.charging
            DotMatrixText(
                text = (if (battery.charging) "+" else "") + "${battery.percent}%",
                dotPitch = 3.4.dp,
                color = if (low) Mono.Alert else Mono.Text2,
                animate = true,
                introKey = introKey,
            )
        }
    }
}

@Composable
private fun DefaultHomeBanner(onSetDefault: () -> Unit) {
    Row(
        Modifier
            .padding(top = 24.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Mono.Grey2)
            .clickable(onClick = onSetDefault)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Make Monodot your home screen", color = Mono.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text("SET", color = Mono.Black, fontSize = 12.sp, letterSpacing = 1.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Mono.White).padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

/** A small dot chevron that breathes gently; tap or swipe up to open the drawer. */
@Composable
private fun DrawerHint(onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "hint")
    val t by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "hintT",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        DotMatrixText(
            "^",
            dotPitch = 3.dp,
            color = Mono.White,
            modifier = Modifier.graphicsLayer {
                alpha = 0.3f + 0.5f * t
                translationY = -4.dp.toPx() * t
            },
        )
    }
}
