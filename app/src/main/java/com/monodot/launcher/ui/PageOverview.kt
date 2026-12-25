package com.monodot.launcher.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.Placed
import com.monodot.launcher.ui.widgets.DotSprite
import com.monodot.launcher.ui.widgets.Sprites
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/** An outline house, for pages that are not the home page. */
private val HOME_LINE = listOf(
    "....#....", "...#.#...", "..#...#..", ".#.....#.", "#########", ".#.....#.", ".#.###.#.", ".#.#.#.#.", ".#######.",
)

/**
 * Every home page side by side, small, after a pinch. A house above each page shows the home page (filled) and lets
 * you make another page the home page. Past the last page there is a page with a plus, to add one.
 */
@Composable
fun PageOverview(
    vm: LauncherViewModel,
    placed: List<Placed>,
    cols: Int,
    rows: Int,
    pageCount: Int,
    homePage: Int,
    startPage: Int,
    aspect: Float,
    onOpenPage: (Int?) -> Unit,
    onSetHome: (Int) -> Unit,
    onAddPage: () -> Unit,
    onRemovePage: (Int) -> Unit,
) {
    val p = LocalPalette.current
    val prefs = vm.prefs
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = startPage.coerceIn(0, pageCount)) { pageCount + 1 }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(260, easing = FastOutSlowInEasing)) }
    BackHandler { onOpenPage(null) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = enter.value }
            .background(Color.Black.copy(alpha = 0.75f))
            .clickable(remember { MutableInteractionSource() }, null) { onOpenPage(null) },
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusSafe).windowInsetsPadding(WindowInsets.navSafe).padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Choose your home page", color = Color.White, fontSize = 20.sp)
            Spacer(Modifier.height(4.dp))
            Text("Swipe through your pages, tap one to open it", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
            Spacer(Modifier.height(18.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val cardW = minOf(maxWidth * 0.62f, (maxHeight - 96.dp) * aspect).coerceAtLeast(0.dp)
                val side = (maxWidth - cardW) / 2
                HorizontalPager(
                    state = pager,
                    contentPadding = PaddingValues(horizontal = side),
                    pageSpacing = 16.dp,
                    modifier = Modifier.fillMaxSize(),
                ) { k ->
                    val off = (pager.currentPage - k + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                    Column(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val s = 1f - 0.08f * off
                                scaleX = s; scaleY = s
                                alpha = 1f - 0.35f * off
                                val e = 0.85f + 0.15f * enter.value
                                scaleX *= e; scaleY *= e
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (k == pageCount) {
                            // The page past the last one: a plus, to add a page.
                            Spacer(Modifier.height(52.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(aspect)
                                    .clip(RoundedCornerShape(22.dp))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                                    .clickable { onAddPage(); scope.launch { pager.animateScrollToPage(k) } },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    DotSprite(Sprites.PLUS, Color.White, Modifier.size(34.dp))
                                    Spacer(Modifier.height(10.dp))
                                    Text("Add page", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
                                }
                            }
                        } else {
                            val isHome = k == homePage
                            // The house: filled on the home page, an outline you can tap on the others.
                            Column(
                                Modifier
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !isHome) { onSetHome(k) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                DotSprite(if (isHome) Sprites.HOME else HOME_LINE, Color.White.copy(alpha = if (isHome) 1f else 0.8f), Modifier.size(22.dp))
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (isHome) "Home page" else "Set as home",
                                    color = Color.White.copy(alpha = if (isHome) 0.9f else 0.7f),
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            PageCard(vm, placed.filter { it.row / rows == k }, cols, rows, aspect, isHome) { onOpenPage(k) }
                            if (!isHome && placed.none { it.row / rows == k }) {
                                Text(
                                    "Remove page",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .padding(top = 10.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onRemovePage(k) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            } else Spacer(Modifier.height(40.dp))
                        }
                    }
                }
            }
            run {
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0..pageCount) {
                        Box(
                            Modifier
                                .size(if (i == pager.currentPage) 7.dp else 5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = if (i == pager.currentPage) 0.95f else 0.4f)),
                        )
                    }
                }
            }
        }
    }
}

/** One page, drawn small: app icons as they are, folders and widgets as soft blocks. */
@Composable
private fun PageCard(vm: LauncherViewModel, items: List<Placed>, cols: Int, rows: Int, aspect: Float, home: Boolean, onClick: () -> Unit) {
    val prefs = vm.prefs
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF262626).copy(alpha = 0.92f))
            .border(if (home) 1.5.dp else 0.dp, Color.White.copy(alpha = if (home) 0.6f else 0f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        val cw = maxWidth / cols.coerceAtLeast(1)
        val ch = maxHeight / rows.coerceAtLeast(1)
        val cell = minOf(cw, ch)
        items.forEach { pl ->
            val x = cw * pl.col
            val y = ch * (pl.row % rows)
            val app = pl.item.appKey?.let { vm.appsByKey[it] }
            if (app != null) {
                Box(Modifier.offset(x, y).size(cw * pl.w, ch * pl.h), contentAlignment = Alignment.Center) {
                    AppIcon(app, prefs.iconStyle, prefs.iconShape, cell * 0.62f)
                }
            } else {
                Box(
                    Modifier
                        .offset(x, y)
                        .size(cw * pl.w, ch * pl.h)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.16f)),
                )
            }
        }
    }
}
