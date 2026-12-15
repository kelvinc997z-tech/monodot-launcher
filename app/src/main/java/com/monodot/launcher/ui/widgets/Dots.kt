package com.monodot.launcher.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.monodot.launcher.ui.LocalDotShape
import com.monodot.launcher.ui.drawDot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Small original dot pictograms ('#' = lit dot). */
object Sprites {
    val SUN = listOf("....#....", ".#.....#.", "...###...", "..#####..", "#.#####.#", "..#####..", "...###...", ".#.....#.", "....#....")
    val MOON = listOf("...####..", "..###....", ".###.....", ".###.....", ".###.....", ".####....", "..######.", "...####..", ".........")
    val CLOUD = listOf(".........", ".........", "...###...", "..#####..", ".#######.", "#########", "#########", ".#######.", ".........")
    val PARTLY = listOf("..#......", "#.###....", ".#####...", ".##.###..", "..######.", ".########", ".########", "..######.", ".........")
    val RAIN = listOf("...###...", "..#####..", ".#######.", "#########", ".#######.", ".........", ".#..#..#.", "#..#..#..", ".........")
    val SNOW = listOf("...###...", "..#####..", ".#######.", "#########", ".#######.", ".........", "#.#.#.#.#", ".........", ".#.#.#.#.")
    val STORM = listOf("...###...", "..#####..", ".#######.", "#########", ".###.###.", "....#....", "...##....", "....#....", "...#.....")
    val FOG = listOf(".........", "#######..", ".........", "..#######", ".........", "#######..", ".........", "..#######", ".........")
    val TORCH = listOf("..#####..", "..#####..", "..#...#..", "...#.#...", "...###...", "...#.#...", "...###...", "...###...", "...###...")
    val ROTATE = listOf("..####...", ".#....#..", "#......#.", "#.....###", "#......#.", "#........", ".#.....#.", "..#####..", ".........")
    val WIFI = listOf(".........", ".#######.", "#.......#", "..#####..", ".#.....#.", "...###...", "..#...#..", "....#....", ".........")
    val BLUETOOTH = listOf("...##....", "...#.#...", "#..#..#..", ".#.#.#...", "..###....", ".#.#.#...", "#..#..#..", "...#.#...", "...##....")
    val VOLUME = listOf("....#....", "...##..#.", "####.#..#", "####..#.#", "####..#.#", "####.#..#", "...##..#.", "....#....", ".........")
    val GLOBE = listOf("..#####..", ".#..#..#.", "#..#.#..#", "#########", "#..#.#..#", "#########", "#..#.#..#", ".#..#..#.", "..#####..")
    val STORAGE = listOf("#########", "#.......#", "#.##....#", "#.......#", "#########", "#.......#", "#.##....#", "#.......#", "#########")
    val BOLT = listOf(".....##..", "....##...", "...##....", "..######.", ".....##..", "....##...", "...##....", "..##.....", ".........")
    val PLUS = listOf(".........", "....#....", "....#....", "....#....", ".#######.", "....#....", "....#....", "....#....", ".........")
    val PALETTE = listOf("..#####..", ".#.....#.", "#.##.##.#", "#.......#", "#.##..###", "#....####", ".#...###.", "..#####..", ".........")
    val PICTURE = listOf("#########", "#.......#", "#.##....#", "#.##....#", "#.....#.#", "#...###.#", "#.#####.#", "#########", ".........")
    val APPS = listOf("##.##.##.", "##.##.##.", ".........", "##.##.##.", "##.##.##.", ".........", "##.##.##.", "##.##.##.", ".........")
    val WIDGETS = listOf("####.####", "####.####", "####.####", ".........", "#########", "#########", "#########", "#########", ".........")
    val GEAR = listOf("...#.#...", ".#.###.#.", "..#####..", "###...###", "..#...#..", "###...###", "..#####..", ".#.###.#.", "...#.#...")
    val HOME = listOf("....#....", "...###...", "..#####..", ".#######.", "#########", ".##...##.", ".##.#.##.", ".##.#.##.", ".#######.")
    val HIDDEN = listOf(".........", "#.......#", ".#.....#.", "..#####..", ".##.#.##.", "..#####..", ".#.....#.", "#.......#", ".........")
    val DRAWER = listOf(".........", "#########", "#.......#", "#.#.#.#.#", "#.......#", "#.#.#.#.#", "#.......#", "#########", ".........")
    val SWIPE = listOf("....#....", "...###...", "..#.#.#..", "....#....", "....#....", "...###...", "..#####..", "..#####..", "...###...")
    val STATUS = listOf("#########", "#.#.#..##", "#########", ".........", ".........", ".........", ".........", ".........", ".........")
    val SHIELD = listOf("..#####..", ".#.....#.", "#.......#", "#...#...#", "#..###..#", "#...#...#", ".#.....#.", "..#...#..", "...###...")
    val INFO = listOf("..#####..", ".#.....#.", "#...#...#", "#.......#", "#...#...#", "#...#...#", "#...#...#", ".#.....#.", "..#####..")
    val SAVE = listOf("#######..", "#.....##.", "#.....#.#", "#.......#", "#.#####.#", "#.#...#.#", "#.#...#.#", "#########", ".........")
    val SEARCH = listOf("..####...", ".#....#..", "#......#.", "#......#.", "#......#.", ".#....#..", "..####...", "......##.", ".......##")
}

/** Draws a [sprite] centred in the available space. */
@Composable
fun DotSprite(sprite: List<String>, color: Color, modifier: Modifier = Modifier, offColor: Color = Color.Transparent) {
    val shape = LocalDotShape.current
    Canvas(modifier) {
        val rows = sprite.size
        val cols = sprite.maxOf { it.length }
        val pitch = min(size.width / cols, size.height / rows)
        val ox = (size.width - pitch * cols) / 2f
        val oy = (size.height - pitch * rows) / 2f
        val r = pitch * 0.4f
        for (y in 0 until rows) for (x in 0 until cols) {
            val on = sprite[y].getOrNull(x) == '#'
            val c = Offset(ox + x * pitch + pitch / 2f, oy + y * pitch + pitch / 2f)
            if (on) drawDot(shape, color, c, r) else if (offColor.alpha > 0f) drawDot(shape, offColor, c, r * 0.8f)
        }
    }
}

/** A ring of [count] dots; the first [fraction] of them are lit, clockwise from the top. */
@Composable
fun DotRing(fraction: Float, color: Color, offColor: Color, modifier: Modifier = Modifier, count: Int = 24, dotScale: Float = 1f) {
    val shape = LocalDotShape.current
    Canvas(modifier) {
        val radius = min(size.width, size.height) / 2f
        val dotR = (radius * PI.toFloat() / count) * 0.42f * dotScale
        val ringR = radius - dotR * 1.4f
        val lit = (fraction.coerceIn(0f, 1f) * count + 0.001f).toInt()
        for (i in 0 until count) {
            val a = -PI / 2 + 2 * PI * i / count
            val c = Offset(center.x + (ringR * cos(a)).toFloat(), center.y + (ringR * sin(a)).toFloat())
            drawDot(shape, if (i < lit) color else offColor, c, dotR)
        }
    }
}

/** A grid of dots filled row by row up to [fraction]. The dot at the edge of progress can use [edgeColor]. */
@Composable
fun DotBar(
    fraction: Float, cols: Int, rows: Int, color: Color, offColor: Color, modifier: Modifier = Modifier,
    edgeColor: Color = color, columnMajor: Boolean = true,
) {
    val shape = LocalDotShape.current
    Canvas(modifier) {
        val pitch = min(size.width / cols, size.height / rows)
        val ox = (size.width - pitch * cols) / 2f
        val oy = (size.height - pitch * rows) / 2f
        val total = cols * rows
        val lit = (fraction.coerceIn(0f, 1f) * total).toInt()
        for (i in 0 until total) {
            val x = if (columnMajor) i / rows else i % cols
            val y = if (columnMajor) i % rows else i / cols
            val c = Offset(ox + x * pitch + pitch / 2f, oy + y * pitch + pitch / 2f)
            val col = when {
                i < lit - 1 -> color
                i == lit - 1 -> edgeColor
                else -> offColor
            }
            drawDot(shape, col, c, pitch * 0.38f)
        }
    }
}

/** A battery outline in dots, with its cells filled up to [fraction] from the left. */
@Composable
fun DotBattery(fraction: Float, color: Color, offColor: Color, outline: Color, modifier: Modifier = Modifier) {
    val shape = LocalDotShape.current
    Canvas(modifier) {
        val cols = 15
        val rows = 7
        val pitch = min(size.width / cols, size.height / rows)
        val ox = (size.width - pitch * cols) / 2f
        val oy = (size.height - pitch * rows) / 2f
        val r = pitch * 0.38f
        val inner = 10
        val lit = (fraction.coerceIn(0f, 1f) * inner + 0.5f).toInt().let { if (fraction > 0.01f) it.coerceAtLeast(1) else it }
        for (y in 0 until rows) for (x in 0 until cols) {
            val c = Offset(ox + x * pitch + pitch / 2f, oy + y * pitch + pitch / 2f)
            val body = x <= 13
            val edge = body && (y == 0 || y == rows - 1 || x == 0 || x == 13)
            val cap = x == 14 && y in 2..4
            val cell = x in 2..11 && y in 2..4
            when {
                edge || cap -> drawDot(shape, outline, c, r)
                cell -> drawDot(shape, if (x - 2 < lit) color else offColor, c, r)
            }
        }
    }
}
