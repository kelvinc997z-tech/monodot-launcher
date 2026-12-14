package com.monodot.launcher.ui

/**
 * A small original 5x7 dot-matrix font. Each glyph is 7 rows; '#' is a lit dot.
 * Glyphs may be narrower than 5 columns (for example ':' and 'I').
 */
object DotFont {
    const val ROWS = 7
    /** Height used when a line holds Chinese, Japanese or Korean, which need more dots to read. */
    const val WIDE_ROWS = 16

    private fun g(vararg rows: String): Array<BooleanArray> {
        require(rows.size == ROWS)
        return Array(rows[0].length) { col -> BooleanArray(ROWS) { row -> rows[row][col] == '#' } }
    }

    private val glyphs: Map<Char, Array<BooleanArray>> = mapOf(
        '0' to g(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        '1' to g("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
        '2' to g(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
        '3' to g("#####", "...#.", "..#..", "...#.", "....#", "#...#", ".###."),
        '4' to g("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        '5' to g("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        '6' to g("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
        '7' to g("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
        '8' to g(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        '9' to g(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
        'A' to g(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'B' to g("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
        'C' to g(".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."),
        'D' to g("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
        'E' to g("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
        'F' to g("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
        'G' to g(".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".####"),
        'H' to g("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'I' to g("###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"),
        'J' to g("..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."),
        'K' to g("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
        'L' to g("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
        'M' to g("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
        'N' to g("#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"),
        'O' to g(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'P' to g("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
        'Q' to g(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
        'R' to g("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
        'S' to g(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
        'T' to g("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
        'U' to g("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'V' to g("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
        'W' to g("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#."),
        'X' to g("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
        'Y' to g("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
        'Z' to g("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
        ':' to g(".", ".", "#", ".", "#", ".", "."),
        '.' to g(".", ".", ".", ".", ".", ".", "#"),
        ',' to g("..", "..", "..", "..", "..", ".#", "#."),
        '-' to g("....", "....", "....", "####", "....", "....", "...."),
        '+' to g(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
        '/' to g("....#", "....#", "...#.", "..#..", ".#...", "#....", "#...."),
        '%' to g("##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##"),
        '?' to g(".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#.."),
        '^' to g("..#..", ".#.#.", "#...#", ".....", ".....", ".....", "....."),
        ' ' to g("...", "...", "...", "...", "...", "...", "..."),
        '°' to g("###", "#.#", "###", "...", "...", "...", "..."),
        '!' to g("#", "#", "#", "#", "#", ".", "#"),
        '(' to g(".#", "#.", "#.", "#.", "#.", "#.", ".#"),
        ')' to g("#.", ".#", ".#", ".#", ".#", ".#", "#."),
        '\'' to g("#", "#", ".", ".", ".", ".", "."),
        '&' to g(".##..", "#..#.", "#.#..", ".#...", "#.#.#", "#..#.", ".##.#"),
    )

    fun has(c: Char): Boolean = glyphs.containsKey(c.uppercaseChar())

    /** Chinese, Japanese and Korean characters (and their full-width punctuation). */
    fun isWide(c: Char): Boolean {
        val code = c.code
        if (code in 0x3000..0x303F || code in 0xFF01..0xFF60) return true
        return when (Character.UnicodeScript.of(code)) {
            Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL, Character.UnicodeScript.BOPOMOFO -> true
            else -> false
        }
    }

    private val wideCache = HashMap<Char, Array<BooleanArray>>()

    /**
     * Draws a CJK character with the phone's own font at 4x size, then samples it down to a
     * 16x16 dot grid: a dot is lit when enough of its square is covered by the stroke.
     * 16 dots is the smallest grid where dense kanji keep their separate strokes.
     */
    private fun wideGlyph(c: Char): Array<BooleanArray> = synchronized(wideCache) {
        wideCache.getOrPut(c) {
            val n = WIDE_ROWS
            val k = 4
            val px = n * k
            val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ALPHA_8)
            val canvas = android.graphics.Canvas(bmp)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = px * 0.94f
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = if (android.os.Build.VERSION.SDK_INT >= 28) {
                    android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 500, false)
                } else android.graphics.Typeface.DEFAULT
            }
            val fm = paint.fontMetrics
            val baseline = px / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(c.toString(), px / 2f, baseline, paint)
            val buf = java.nio.ByteBuffer.allocate(bmp.rowBytes * px)
            bmp.copyPixelsToBuffer(buf)
            val stride = bmp.rowBytes
            bmp.recycle()
            val grid = Array(n) { col ->
                BooleanArray(n) { row ->
                    var sum = 0
                    for (y in 0 until k) for (x in 0 until k) {
                        sum += buf.get((row * k + y) * stride + col * k + x).toInt() and 0xFF
                    }
                    sum / (k * k) > 84
                }
            }
            // Trim empty columns at the sides so characters sit close, like the Latin glyphs.
            val used = grid.indices.filter { col -> grid[col].any { it } }
            if (used.isEmpty()) Array(n / 2) { BooleanArray(n) } else grid.sliceArray(used.first()..used.last())
        }
    }

    fun glyph(c: Char): Array<BooleanArray> = glyphs[c.uppercaseChar()] ?: glyphs.getValue('?')

    /** Lays out [text] into a column-major grid of dots, with one blank column between glyphs. */
    fun layout(text: String): DotLayout {
        val wide = text.any { isWide(it) }
        val rows = if (wide) WIDE_ROWS else ROWS
        // Latin glyphs sit on the same baseline as the CJK ones when the two are mixed.
        val shift = if (wide) (WIDE_ROWS - ROWS) / 2 + 1 else 0
        val cols = ArrayList<BooleanArray>()
        text.forEachIndexed { i, c ->
            if (i > 0) cols.add(BooleanArray(rows))
            if (wide && isWide(c)) {
                cols.addAll(wideGlyph(c))
            } else {
                glyph(c).forEach { col -> cols.add(BooleanArray(rows) { r -> r - shift in col.indices && col[r - shift] }) }
            }
        }
        return DotLayout(cols, rows)
    }

    /** Keeps only characters the font can draw (including CJK); others become spaces. */
    fun sanitize(text: String): String =
        text.uppercase().map { if (has(it) || isWide(it)) it else ' ' }.joinToString("").trim().replace(Regex(" {2,}"), " ")

    /** Shortens [text] to about [maxColumns] dots wide. */
    fun fit(text: String, maxColumns: Int): String {
        var t = text
        while (t.length > 1 && layout(t).columns > maxColumns) t = t.dropLast(1)
        return t.trimEnd()
    }
}

class DotLayout(private val cols: List<BooleanArray>, val rows: Int = DotFont.ROWS) {
    val columns: Int get() = cols.size
    fun isOn(col: Int, row: Int): Boolean = col in cols.indices && row in 0 until rows && cols[col][row]
}
