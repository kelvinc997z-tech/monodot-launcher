package com.monodot.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.ui.widgets.DotSprite
import com.monodot.launcher.ui.widgets.Sprites
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val CHECK = listOf(
    ".........", "........#", ".......##", "#.....##.", "##...##..", ".##.##...", "..###....", "...#.....", ".........",
)

private const val STEPS = 4

/**
 * The first-run guide: a welcome, making Monodot the home app, picking how apps are found, and a few things worth knowing.
 * Shown once after install, and again from Settings. Every choice here can be changed later in Settings.
 */
@Composable
fun SetupGuide(vm: LauncherViewModel, isDefault: Boolean, onSetDefault: () -> Unit, onFinish: () -> Unit) {
    val p = LocalPalette.current
    val prefs = vm.prefs
    val haptics = LocalHapticFeedback.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var homeOnly by rememberSaveable { mutableStateOf(prefs.homeOnly) }
    fun go(to: Int) {
        forward = to > step
        step = to.coerceIn(0, STEPS - 1)
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    BackHandler(enabled = true) { if (step > 0) go(step - 1) }

    // Once Monodot becomes the home app on that step, move on by itself.
    var wasDefault by remember { mutableStateOf(isDefault) }
    LaunchedEffect(isDefault) {
        if (isDefault && !wasDefault && step == 1) { delay(900); if (step == 1) go(2) }
        wasDefault = isDefault
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            // Nothing behind the guide takes touches.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        DotField(Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
        ) {
            // Progress dots, and a way out.
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until STEPS) {
                    val w by animateDpAsState(if (i == step) 22.dp else 6.dp, spring(0.8f, Spring.StiffnessMediumLow), label = "pd")
                    val a by animateFloatAsState(if (i <= step) 1f else 0.3f, tween(300), label = "pa")
                    Box(
                        Modifier
                            .padding(end = 6.dp)
                            .size(w, 6.dp)
                            .graphicsLayer { alpha = a }
                            .clip(RoundedCornerShape(3.dp))
                            .background(p.fg),
                    )
                }
                Spacer(Modifier.weight(1f))
                val skipAlpha by animateFloatAsState(if (step < STEPS - 1) 1f else 0f, tween(250), label = "skip")
                Text(
                    "Skip", color = p.fg2, fontSize = 15.sp,
                    modifier = Modifier
                        .graphicsLayer { alpha = skipAlpha }
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = step < STEPS - 1) { onFinish() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val d = if (forward) 1 else -1
                    (slideInHorizontally(tween(420, easing = FastOutSlowInEasing)) { d * it / 5 } + fadeIn(tween(360, 80))) togetherWith
                        (slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { -d * it / 6 } + fadeOut(tween(200)))
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "setup",
            ) { s ->
                when (s) {
                    0 -> WelcomeStep { go(1) }
                    1 -> HomeAppStep(isDefault, onSetDefault, onNext = { go(2) })
                    2 -> ModeStep(homeOnly, { homeOnly = it; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }) {
                        vm.setHomeOnly(homeOnly)
                        go(3)
                    }
                    else -> DoneStep(homeOnly = prefs.homeOnly, onFinish = onFinish)
                }
            }
        }
    }
}

/** Fades and lifts a part of a step into place, one after another. */
@Composable
private fun Modifier.reveal(order: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(110L + 85L * order)
        a.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
    return graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 22.dp.toPx() }
}

@Composable
private fun StepTitle(number: String?, title: String, body: String, first: Int = 0) {
    val p = LocalPalette.current
    Column {
        if (number != null) {
            DotMatrixText(number, Modifier.reveal(first), dotPitch = 4.dp, color = p.fg3)
            Spacer(Modifier.height(18.dp))
        }
        Text(title, color = p.fg, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Light, modifier = Modifier.reveal(first + 1))
        Spacer(Modifier.height(12.dp))
        Text(body, color = p.fg2, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.reveal(first + 2))
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.weight(1f))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = remember { DotFont.layout("MONODOT").columns.coerceAtLeast(1) }
            val pitch = min(maxWidth.value / cols, 8f).dp
            DotMatrixText(
                "MONODOT", dotPitch = pitch, color = p.fg, offColor = p.dotOff,
                animate = true, introKey = 1, durationMillis = 1300,
            )
        }
        Spacer(Modifier.height(36.dp))
        StepTitle(null, "A calm home screen, made of dots", "Two quick choices, and your phone is ready.", first = 4)
        Spacer(Modifier.weight(1.3f))
        PillButton("Get started", Modifier.fillMaxWidth().reveal(8), onClick = onNext)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun HomeAppStep(isDefault: Boolean, onSetDefault: () -> Unit, onNext: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        StepTitle("01", "Make Monodot your home screen", "Then the home button and swiping up from the bottom bring you back here.")
        Box(Modifier.weight(1f).fillMaxWidth().reveal(3), contentAlignment = Alignment.Center) {
            HomeBeacon(isDefault, Modifier.size(220.dp))
        }
        if (isDefault) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DotSprite(CHECK, p.fg, Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Monodot is your home app", color = p.fg, fontSize = 15.sp)
            }
            PillButton("Next", Modifier.fillMaxWidth(), onClick = onNext)
        } else {
            PillButton("Set as home screen", Modifier.fillMaxWidth().reveal(4), onClick = onSetDefault)
            Spacer(Modifier.height(10.dp))
            PillButton("Later", Modifier.fillMaxWidth().reveal(5), primary = false, onClick = onNext)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ModeStep(homeOnly: Boolean, onPick: (Boolean) -> Unit, onNext: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        StepTitle("02", "How do you want to find your apps?", "You can change this any time in Settings.")
        Spacer(Modifier.height(24.dp))
        Row(
            Modifier.weight(1f).fillMaxWidth().reveal(3),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeCard(
                false, !homeOnly, "App drawer", "Home keeps your favourites. Swipe up for every app.",
                Modifier.weight(1f),
            ) { onPick(false) }
            ModeCard(
                true, homeOnly, "Home screen only", "Every app sits on your home pages. Swipe up to search.",
                Modifier.weight(1f),
            ) { onPick(true) }
        }
        Spacer(Modifier.height(24.dp))
        PillButton("Next", Modifier.fillMaxWidth().reveal(5), onClick = onNext)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ModeCard(homeOnly: Boolean, selected: Boolean, title: String, body: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val k by animateFloatAsState(if (selected) 1f else 0f, spring(0.7f, Spring.StiffnessMediumLow), label = "card")
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier
            .graphicsLayer { val s = 0.95f + 0.05f * k; scaleX = s; scaleY = s }
            .clip(shape)
            .background(p.card)
            .border(if (selected) 2.dp else 1.dp, if (selected) p.fg else p.line, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ModePreview(homeOnly, selected, Modifier.fillMaxWidth(0.86f).aspectRatio(0.52f).graphicsLayer { alpha = 0.45f + 0.55f * k })
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A ring that fills when picked.
            Box(
                Modifier.size(16.dp).clip(RoundedCornerShape(50)).border(1.5.dp, if (selected) p.fg else p.fg3, RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(8.dp).graphicsLayer { scaleX = k; scaleY = k }.clip(RoundedCornerShape(50)).background(p.fg))
            }
            Spacer(Modifier.width(8.dp))
            FitText(title, color = p.fg, maxSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        Text(body, color = p.fg2, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.heightIn(min = 48.dp))
    }
}

@Composable
private fun DoneStep(homeOnly: Boolean, onFinish: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { DoneMark(Modifier.size(96.dp)) }
        Spacer(Modifier.height(24.dp))
        StepTitle(null, "You're all set", "A few things worth knowing:", first = 2)
        Spacer(Modifier.height(22.dp))
        Tip(Sprites.SWIPE, if (homeOnly) "Swipe up to search your apps" else "Swipe up to see all your apps", 5)
        Tip(Sprites.APPS, "Hold an app or widget to move it. Drag it to the top to remove it.", 6)
        Tip(Sprites.GEAR, "Hold an empty spot on home for widgets and Settings", 7)
        Spacer(Modifier.weight(1f))
        PillButton("Start using Monodot", Modifier.fillMaxWidth().reveal(9), onClick = onFinish)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Tip(sprite: List<String>, text: String, order: Int) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp).reveal(order), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(p.cardHigh),
            contentAlignment = Alignment.Center,
        ) { DotSprite(sprite, p.fg, Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp))
        Text(text, color = p.fg, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

// ---- drawings ----

private fun ease(x: Float, a: Float, b: Float): Float = FastOutSlowInEasing.transform(((x - a) / (b - a)).coerceIn(0f, 1f))

/** A quiet field of dots behind the guide, with a soft wave of light passing over it. */
@Composable
private fun DotField(modifier: Modifier) {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "field")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "wave")
    val shape = LocalDotShape.current
    Canvas(modifier) {
        val pitch = 22.dp.toPx()
        val r = 1.3.dp.toPx()
        val diag = size.width + size.height
        val front = phase * (diag + 600f) - 300f
        var y = pitch / 2f
        while (y < size.height) {
            var x = pitch / 2f
            while (x < size.width) {
                val d = kotlin.math.abs(x + y - front)
                val glow = (1f - d / 260f).coerceIn(0f, 1f)
                val a = 0.045f + 0.11f * glow * glow
                drawDot(shape, p.fg.copy(alpha = a), Offset(x, y), r * (1f + 0.5f * glow))
                x += pitch
            }
            y += pitch
        }
    }
}

/** The home sprite in a circle, with rings of dots going out from it until Monodot is the home app. */
@Composable
private fun HomeBeacon(done: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val shape = LocalDotShape.current
    val t = rememberInfiniteTransition(label = "beacon")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "ring")
    val calm by animateFloatAsState(if (done) 0f else 1f, tween(600), label = "calm")
    val swap by animateFloatAsState(if (done) 1f else 0f, spring(0.6f, Spring.StiffnessMediumLow), label = "swap")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val inner = size.minDimension * 0.26f
            val outer = size.minDimension * 0.5f
            for (k in 0 until 3) {
                val f = (phase + k / 3f) % 1f
                val rad = inner + (outer - inner) * f
                val n = (rad / 7.dp.toPx()).toInt().coerceAtLeast(12)
                val a = (1f - f) * 0.5f * calm
                if (a <= 0.01f) continue
                for (i in 0 until n) {
                    val ang = 2 * PI * i / n
                    drawDot(shape, p.fg.copy(alpha = a), Offset(c.x + rad * cos(ang).toFloat(), c.y + rad * sin(ang).toFloat()), 1.6.dp.toPx())
                }
            }
            // A steady ring once it's done.
            if (calm < 1f) {
                val rad = inner + 14.dp.toPx()
                val n = 36
                for (i in 0 until n) {
                    val ang = 2 * PI * i / n - PI / 2
                    drawDot(shape, p.fg.copy(alpha = (1f - calm) * 0.8f), Offset(c.x + rad * cos(ang).toFloat(), c.y + rad * sin(ang).toFloat()), 1.8.dp.toPx())
                }
            }
        }
        Box(
            Modifier.size(104.dp).clip(RoundedCornerShape(50)).background(p.cardHigh),
            contentAlignment = Alignment.Center,
        ) {
            DotSprite(Sprites.HOME, p.fg, Modifier.size(46.dp).graphicsLayer { alpha = 1f - swap; val s = 1f - 0.3f * swap; scaleX = s; scaleY = s })
            DotSprite(CHECK, p.fg, Modifier.size(46.dp).graphicsLayer { alpha = swap; val s = 0.6f + 0.4f * swap; scaleX = s; scaleY = s })
        }
    }
}

/** A ring of dots that fills around, then a check. */
@Composable
private fun DoneMark(modifier: Modifier) {
    val p = LocalPalette.current
    val shape = LocalDotShape.current
    val fill = remember { Animatable(0f) }
    val check = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(150)
        fill.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
        check.animateTo(1f, spring(0.55f, Spring.StiffnessMediumLow))
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val n = 28
            val rad = size.minDimension / 2f - 3.dp.toPx()
            for (i in 0 until n) {
                val ang = 2 * PI * i / n - PI / 2
                val lit = ((fill.value * n) - i).coerceIn(0f, 1f)
                val at = Offset(center.x + rad * cos(ang).toFloat(), center.y + rad * sin(ang).toFloat())
                drawDot(shape, p.dotOff, at, 2.4.dp.toPx())
                if (lit > 0f) drawDot(shape, p.fg.copy(alpha = lit), at, 2.4.dp.toPx() * (0.6f + 0.4f * lit))
            }
        }
        DotSprite(CHECK, p.fg, Modifier.size(38.dp).graphicsLayer { alpha = check.value.coerceIn(0f, 1f); val s = 0.5f + 0.5f * check.value; scaleX = s; scaleY = s })
    }
}

/** A small phone that shows each way of finding apps, moving while its card is picked. */
@Composable
private fun ModePreview(homeOnly: Boolean, active: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val shape = LocalDotShape.current
    val t = rememberInfiniteTransition(label = "mode")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "phase")
    val on by animateFloatAsState(if (active) 1f else 0f, tween(400), label = "on")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(w * 0.16f)
        drawRoundRect(p.bg, cornerRadius = corner)
        val body = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }
        clipPath(body) {
            val pad = w * 0.11f
            val ir = w * 0.068f
            val ink = p.fg
            fun icon(x: Float, y: Float, a: Float = 1f) = drawCircle(ink.copy(alpha = 0.82f * a), ir, Offset(x, y))
            fun colX(i: Int) = pad + (i + 0.5f) * (w - 2 * pad) / 4f
            val rowGap = (w - 2 * pad) / 4f
            fun clock(x: Float, y: Float) {
                val pitch = w * 0.034f
                listOf("09", "41").forEachIndexed { line, s ->
                    val l = DotFont.layout(s)
                    for (c in 0 until l.columns) for (r in 0 until l.rows) if (l.isOn(c, r)) {
                        drawDot(shape, ink, Offset(x + c * pitch, y + (r + line * (l.rows + 2)) * pitch), pitch * 0.38f)
                    }
                }
            }
            if (!homeOnly) {
                // Home: a clock, a few favourites and the search bar. Swiping up brings the app drawer.
                clock(pad, h * 0.1f)
                val dockY = h - pad - ir
                for (i in 0 until 4) icon(colX(i), dockY)
                for (i in 0 until 4) icon(colX(i), dockY - rowGap)
                drawRoundRect(ink.copy(alpha = 0.16f), Offset(pad, dockY - rowGap * 2 - ir * 0.7f), Size(w - 2 * pad, ir * 1.4f), CornerRadius(ir))
                val s = (ease(phase, 0.2f, 0.4f) - ease(phase, 0.74f, 0.92f)) * on
                // The finger that swipes up.
                val fa = (ease(phase, 0.08f, 0.16f) - ease(phase, 0.32f, 0.4f)) * on
                if (fa > 0f) drawCircle(ink.copy(alpha = 0.35f * fa), w * 0.07f, Offset(w / 2f, h * (0.92f - 0.3f * ease(phase, 0.12f, 0.38f))))
                if (s > 0.001f) {
                    val top = h - s * h * 0.8f
                    drawRoundRect(p.cardHigh, Offset(0f, top), Size(w, h), CornerRadius(w * 0.12f))
                    drawRoundRect(ink.copy(alpha = 0.3f), Offset(w * 0.4f, top + w * 0.05f), Size(w * 0.2f, w * 0.025f), CornerRadius(w))
                    for (r in 0 until 5) for (c in 0 until 4) {
                        val y = top + w * 0.2f + r * rowGap
                        icon(colX(c), y, s)
                    }
                }
            } else {
                // Every app on the pages, which slide sideways.
                val o = (ease(phase, 0.25f, 0.45f) - ease(phase, 0.72f, 0.9f)) * on
                val shift = -o * w
                clock(pad + shift, h * 0.1f)
                for (r in 0 until 3) for (c in 0 until 4) icon(colX(c) + shift, h * 0.48f + r * rowGap)
                for (r in 0 until 6) for (c in 0 until 4) icon(colX(c) + shift + w, h * 0.12f + r * rowGap)
                val fa = (ease(phase, 0.15f, 0.25f) - ease(phase, 0.4f, 0.48f)) * on
                if (fa > 0f) drawCircle(ink.copy(alpha = 0.35f * fa), w * 0.07f, Offset(w * (0.8f - 0.5f * ease(phase, 0.2f, 0.45f)), h * 0.6f))
                // Page dots.
                val dy = h - pad * 0.7f
                for (i in 0 until 2) {
                    val activeK = if (i == 0) 1f - o else o
                    val dw = w * (0.035f + 0.06f * activeK)
                    val x0 = w / 2f + (i - 0.5f) * w * 0.11f - dw / 2f
                    drawRoundRect(ink.copy(alpha = 0.3f + 0.6f * activeK), Offset(x0, dy - w * 0.0175f), Size(dw, w * 0.035f), CornerRadius(w))
                }
            }
        }
        drawRoundRect(p.fg.copy(alpha = 0.35f), cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
    }
}
