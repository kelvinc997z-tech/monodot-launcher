"""Builds res/font/monodot_dot.ttf from the 5x7 glyphs in ui/DotFont.kt.

Every lit cell becomes a round dot. Lower-case letters use the capital glyphs.
Run: python3 tools/make_dot_font.py  (needs fonttools)
"""
import math, re, sys
from pathlib import Path
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/java/com/monodot/launcher/ui/DotFont.kt"
OUT = ROOT / "app/src/main/res/font/monodot_dot.ttf"

UPM, PITCH, R = 1000, 100, 42
text = SRC.read_text(encoding="utf-8")
glyphs = {}
for m in re.finditer(r"'(\\'|[^'])' to g\(([^)]*)\)", text):
    ch = m.group(1).replace("\\'", "'")
    rows = re.findall(r'"([^"]*)"', m.group(2))
    if len(rows) == 7:
        glyphs[ch] = rows
assert "A" in glyphs and "0" in glyphs, "could not read DotFont.kt"

def draw_dot(pen, cx, cy):
    # A circle from 8 off-curve points, which TrueType closes with implied on-curve points.
    k = R / math.cos(math.pi / 8)
    pts = [(round(cx + k * math.cos(-i * math.pi / 4 + math.pi / 8)), round(cy + k * math.sin(-i * math.pi / 4 + math.pi / 8))) for i in range(8)]
    start = ((pts[-1][0] + pts[0][0]) / 2, (pts[-1][1] + pts[0][1]) / 2)
    start = (round(start[0]), round(start[1]))
    pen.moveTo(start)
    pen.qCurveTo(*pts, start)
    pen.closePath()

def name_for(ch):
    return "space" if ch == " " else f"uni{ord(ch):04X}"

order = [".notdef"]
cmap, outlines, widths = {}, {}, {}
pen = TTGlyphPen(None)
outlines[".notdef"] = pen.glyph(); widths[".notdef"] = (500, 0)
for ch, rows in glyphs.items():
    g = name_for(ch)
    pen = TTGlyphPen(None)
    cols = len(rows[0])
    for r, row in enumerate(rows):
        for c, v in enumerate(row):
            if v == "#":
                draw_dot(pen, PITCH // 2 + c * PITCH, (6 - r) * PITCH + PITCH // 2)
    outlines[g] = pen.glyph()
    widths[g] = ((cols + 1) * PITCH, 0)
    order.append(g)
    cmap[ord(ch)] = g
    if ch.isalpha() and ch.lower() != ch:
        cmap[ord(ch.lower())] = g

fb = FontBuilder(UPM, isTTF=True)
fb.setupGlyphOrder(order)
fb.setupCharacterMap(cmap)
fb.setupGlyf(outlines)
fb.setupHorizontalMetrics(widths)
fb.setupHorizontalHeader(ascent=900, descent=-250)
fb.setupNameTable({"familyName": "Monodot Dot", "styleName": "Regular"})
fb.setupOS2(sTypoAscender=900, sTypoDescender=-250, sTypoLineGap=0, usWinAscent=900, usWinDescent=250)
fb.setupPost()
fb.save(str(OUT))
print("wrote", OUT, len(order) - 1, "glyphs")
