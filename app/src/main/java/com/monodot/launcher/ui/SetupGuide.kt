package com.monodot.launcher.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.foundation.layout.fillMaxHeight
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
    // The whole first-run guide is written in Monodot's own dot font.
    androidx.compose.material3.ProvideTextStyle(androidx.compose.material3.LocalTextStyle.current.copy(fontFamily = Fonts.dot)) {
        SetupGuideSteps(vm, isDefault, onSetDefault, onFinish)
    }
}

@Composable
private fun SetupGuideSteps(vm: LauncherViewModel, isDefault: Boolean, onSetDefault: () -> Unit, onFinish: () -> Unit) {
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


    Box(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            // Nothing behind the guide takes touches.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        DotField(Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusSafe).windowInsetsPadding(WindowInsets.navSafe).padding(horizontal = 28.dp),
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
                    1 -> ModeStep(homeOnly, { homeOnly = it; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }) {
                        vm.setHomeOnly(homeOnly)
                        go(2)
                    }
                    // Two gestures for the pages, told for the mode they just picked.
                    2 -> GesturesStep(homeOnly) { go(3) }
                    // Last, and up to them: making Monodot the home app.
                    else -> HomeAppStep(isDefault, onSetDefault, onFinish = onFinish)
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
            val pitch = min(maxWidth.value / cols, 5f).dp
            DotMatrixText("MONODOT", dotPitch = pitch, color = p.fg, animate = true, introKey = 1, durationMillis = 900)
        }
        Spacer(Modifier.height(36.dp))
        StepTitle(null, "Set up Monodot", "Two quick choices to get your home screen ready.", first = 4)
        Spacer(Modifier.weight(1.3f))
        PillButton("Get started", Modifier.fillMaxWidth().reveal(8), onClick = onNext)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun HomeAppStep(isDefault: Boolean, onSetDefault: () -> Unit, onFinish: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        StepTitle("03", "Make Monodot your home screen", "Optional. The home button will then bring you here. You can also do this later in Settings.")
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
            PillButton("Done", Modifier.fillMaxWidth(), onClick = onFinish)
        } else {
            PillButton("Set it now", Modifier.fillMaxWidth().reveal(4), onClick = onSetDefault)
            Spacer(Modifier.height(10.dp))
            PillButton("Not now", Modifier.fillMaxWidth().reveal(5), primary = false, onClick = onFinish)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ModeStep(homeOnly: Boolean, onPick: (Boolean) -> Unit, onNext: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        StepTitle("01", "How do you want to find your apps?", "You can change this any time in Settings.")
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
private fun GesturesStep(homeOnly: Boolean, onNext: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        StepTitle(
            "02", "Two gestures for your pages",
            if (homeOnly) "Your apps live on pages. These two keep them easy to manage."
            else "Home can have more than one page. These two help you move around.",
        )
        Spacer(Modifier.height(24.dp))
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GestureCard(
                "Pinch to see every page",
                "Choose which page is home, or add a new one.",
                Modifier.weight(1f).reveal(3),
            ) { m -> PinchDemo(m) }
            GestureCard(
                "Drag up to send home",
                if (homeOnly) "Hold an app on another page and drag it to the top. The other pages stay in A to Z order."
                else "Hold an app on another page and drag it to the top to bring it home.",
                Modifier.weight(1f).reveal(4),
            ) { m -> DragUpDemo(m) }
        }
        Spacer(Modifier.height(24.dp))
        PillButton("Next", Modifier.fillMaxWidth().reveal(6), onClick = onNext)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun GestureCard(title: String, body: String, modifier: Modifier, demo: @Composable (Modifier) -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(p.card)
            .border(1.dp, p.line, RoundedCornerShape(26.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        demo(Modifier.fillMaxHeight().aspectRatio(0.52f))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(body, color = p.fg2, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

/** Two fingers pinch, and home steps back into a row of small pages with a house over the home one. */
@Composable
private fun PinchDemo(modifier: Modifier) {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "pinch")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "p")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(w * 0.16f)
        val ink = p.fg
        drawRoundRect(p.bg, cornerRadius = corner)
        clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }) {
            val z = ease(phase, 0.3f, 0.5f) - ease(phase, 0.82f, 0.95f)
            // The pages: full size at first, then three small ones side by side.
            val pw = w * (1f - 0.62f * z)
            val ph = h * (1f - 0.62f * z)
            val top = h * 0.5f - ph / 2f + h * 0.05f * z
            for (k in -1..1) {
                val cx = w / 2f + k * (pw + w * 0.06f)
                val a = if (k == 0) 1f else z
                if (a <= 0.01f) continue
                drawRoundRect(ink.copy(alpha = 0.1f * a + 0.06f * z), Offset(cx - pw / 2f, top), Size(pw, ph), CornerRadius(w * 0.1f))
                val ir = pw * 0.07f
                val pad = pw * 0.14f
                for (r in 0 until 3) for (c in 0 until 4) {
                    val x = cx - pw / 2f + pad + (c + 0.5f) * (pw - 2 * pad) / 4f
                    val y = top + ph * (if (k == 0) 0.58f else 0.2f) + r * (pw - 2 * pad) / 4f
                    drawCircle(ink.copy(alpha = 0.8f * a), ir, Offset(x, y))
                }
                // The house over each page: full over home.
                if (z > 0.05f) {
                    val hx = cx
                    val hy = top - w * 0.1f
                    val hs = w * 0.035f
                    val path = Path().apply {
                        moveTo(hx, hy - hs); lineTo(hx + hs, hy); lineTo(hx + hs * 0.7f, hy); lineTo(hx + hs * 0.7f, hy + hs)
                        lineTo(hx - hs * 0.7f, hy + hs); lineTo(hx - hs * 0.7f, hy); lineTo(hx - hs, hy); close()
                    }
                    if (k == 0) drawPath(path, ink.copy(alpha = z))
                    else drawPath(path, ink.copy(alpha = 0.6f * z), style = Stroke(1.dp.toPx()))
                }
            }
            // Two fingers coming together.
            val fa = ease(phase, 0.06f, 0.14f) - ease(phase, 0.48f, 0.56f)
            if (fa > 0f) {
                val g = ease(phase, 0.14f, 0.48f)
                val dx = w * (0.32f - 0.2f * g)
                val dy = h * (0.18f - 0.11f * g)
                drawCircle(ink.copy(alpha = 0.35f * fa), w * 0.07f, Offset(w / 2f - dx, h / 2f - dy))
                drawCircle(ink.copy(alpha = 0.35f * fa), w * 0.07f, Offset(w / 2f + dx, h / 2f + dy))
            }
        }
        drawRoundRect(p.fg.copy(alpha = 0.35f), cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
    }
}

/** An app is picked up, carried to the bar at the top, and the page slides over to home with it. */
@Composable
private fun DragUpDemo(modifier: Modifier) {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "dragup")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4400, easing = LinearEasing)), label = "p")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(w * 0.16f)
        val ink = p.fg
        drawRoundRect(p.bg, cornerRadius = corner)
        clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }) {
            val pad = w * 0.11f
            val ir = w * 0.068f
            val gap = (w - 2 * pad) / 4f
            fun colX(i: Int) = pad + (i + 0.5f) * gap
            val lift = ease(phase, 0.1f, 0.18f)
            val up = ease(phase, 0.2f, 0.42f)
            val slide = ease(phase, 0.48f, 0.66f)
            val drop = ease(phase, 0.7f, 0.8f)
            val back = ease(phase, 0.9f, 0.99f)
            val shift = (slide - back) * w
            // Home page on the left: a clock and a short row. The other page: a grid of apps.
            for (c in 0 until 4) drawRoundRect(ink.copy(alpha = 0.5f), Offset(colX(c) - ir * 0.6f - w + shift, h * 0.14f), Size(ir * 1.2f, ir * 2f), CornerRadius(ir * 0.4f))
            for (c in 0 until 3) drawCircle(ink.copy(alpha = 0.82f), ir, Offset(colX(c) - w + shift, h * 0.5f))
            for (r in 0 until 5) for (c in 0 until 4) {
                if (r == 2 && c == 1) continue
                drawCircle(ink.copy(alpha = 0.82f), ir, Offset(colX(c) + shift, h * 0.3f + r * gap))
            }
            // The bar at the top, with home on its left half.
            val bar = (up - drop).coerceIn(0f, 1f)
            if (bar > 0f) {
                val hot = ease(phase, 0.38f, 0.44f) * (1f - drop)
                drawRoundRect(ink.copy(alpha = (0.12f + 0.4f * hot) * bar), Offset(w * 0.06f, h * 0.05f), Size(w * 0.42f, h * 0.07f), CornerRadius(w))
                drawRoundRect(ink.copy(alpha = 0.12f * bar), Offset(w * 0.52f, h * 0.05f), Size(w * 0.42f, h * 0.07f), CornerRadius(w))
            }
            // The app in hand.
            val sx = colX(1)
            val sy = h * 0.3f + 2 * gap
            val ex = w * 0.27f
            val ey = h * 0.085f
            val tx = colX(3) - w + w
            val ty = h * 0.5f
            val x = if (drop > 0f) ex + (tx - ex) * drop else sx + (ex - sx) * up
            val y = if (drop > 0f) ey + (ty - ey) * drop else sy + (ey - sy) * up
            val scale = 1f + 0.18f * lift * (1f - drop)
            val gone = 1f - back
            drawCircle(ink.copy(alpha = gone), ir * scale, Offset(x, y))
            val fa = lift * (1f - drop)
            if (fa > 0f) drawCircle(ink.copy(alpha = 0.3f * fa), w * 0.08f, Offset(x, y + ir * 0.4f))
        }
        drawRoundRect(p.fg.copy(alpha = 0.35f), cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
    }
}

// ---- drawings ----

private fun ease(x: Float, a: Float, b: Float): Float = FastOutSlowInEasing.transform(((x - a) / (b - a)).coerceIn(0f, 1f))

/** A quiet field of dots behind the guide, with a soft wave of light passing over it. */
@Composable
private fun DotField(modifier: Modifier) {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "field")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(10000, easing = LinearEasing)), label = "wave")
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
                val a = 0.04f + 0.05f * glow * glow
                drawDot(shape, p.fg.copy(alpha = a), Offset(x, y), r)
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
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3400, easing = LinearEasing)), label = "ring")
    val calm by animateFloatAsState(if (done) 0f else 1f, tween(600), label = "calm")
    val swap by animateFloatAsState(if (done) 1f else 0f, spring(0.6f, Spring.StiffnessMediumLow), label = "swap")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val inner = size.minDimension * 0.26f
            val outer = size.minDimension * 0.5f
            for (k in 0 until 2) {
                val f = (phase + k / 2f) % 1f
                val rad = inner + (outer - inner) * f
                val n = (rad / 7.dp.toPx()).toInt().coerceAtLeast(12)
                val a = (1f - f) * 0.3f * calm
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
