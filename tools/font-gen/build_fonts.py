"""How the app's font files were made (owner, 2 Dec 2026: Plus Jakarta Sans, his font guide).

  git clone --depth 1 https://github.com/tokotype/PlusJakartaSans   (version 2.071, OFL)
  python3 build_fonts.py PlusJakartaSans/fonts/ttf <out> space=35 Regular=1180 Medium=1194 Bold=1179 BoldItalic=1270 Black=1196

The unitsPerEm numbers were found by measuring ~4,000 of the app's own words: with them each file writes every line
as wide as the old TrueFind Sans (Lato at 92 %) did, so no screen's layout changes.

TrueFind Sans 2 = Plus Jakarta Sans (OFL, tokotype) drawn at the same text widths as TrueFind Sans 1 (Lato at 92 %),
so every screen keeps its layout. Only head.unitsPerEm changes (the outlines stay as drawn); line height = the old files'."""
import sys
from fontTools.ttLib import TTFont
from fontTools import subset

SRC = sys.argv[1]           # folder with PlusJakartaSans-*.ttf
OUT = sys.argv[2]
UPMS = dict(arg.split("=") for arg in sys.argv[3:] if "=" in arg)  # e.g. Regular=1160
SPACE_ADD = int(UPMS.pop("space", 35))

# old line box (TrueFind Sans 1 = Carlito's): ascent 2070, descent 584 at UPM 2174
ASC, DESC = 2070 / 2174, 584 / 2174

FILES = [
    # out name,   source,            weight, italic, style name, bold bit
    ("Regular",    "Regular",          400, False, "Regular",     False),
    ("Medium",     "Medium",           500, False, "Medium",      False),
    ("Bold",       "SemiBold",         600, False, "Bold",        True),
    ("BoldItalic", "SemiBoldItalic",   600, True,  "Bold Italic", True),
    ("Black",      "ExtraBold",        800, False, "Black",       False),
]

UNICODES = []
for a, b in [(0x20, 0x7E), (0xA0, 0x24F), (0x2B0, 0x2FF), (0x300, 0x36F), (0x1E00, 0x1EFF), (0x2000, 0x206F),
             (0x20A0, 0x20CF), (0x2100, 0x214F), (0x2150, 0x218F), (0x2190, 0x21FF), (0x2200, 0x22FF),
             (0x2300, 0x23FF), (0x25A0, 0x25FF), (0x2600, 0x26FF), (0x2700, 0x27BF), (0xFB00, 0xFB06)]:
    UNICODES += range(a, b + 1)

for out, src, weight, italic, style, boldbit in FILES:
    upm = int(UPMS[out])
    f = TTFont(f"{SRC}/PlusJakartaSans-{src}.ttf")
    opts = subset.Options()
    opts.layout_features = ["*"]
    opts.name_IDs = ["*"]
    opts.name_languages = ["*"]
    opts.hinting = False            # no TrueType hints (Android draws without them)
    opts.glyph_names = False
    opts.notdef_outline = True
    opts.drop_tables += ["DSIG"]
    s = subset.Subsetter(opts)
    s.populate(unicodes=UNICODES)
    s.subset(f)

    # a little more room between words (Plus Jakarta Sans' own space is tight: 0.17 em)
    cm = f.getBestCmap(); hm = f["hmtx"]
    for cp in (0x20, 0xA0):
        g = cm.get(cp)
        if g: adv, lsb = hm[g]; hm[g] = (adv + SPACE_ADD, lsb)
    # commas and full stops sit a little closer to the word before them (in the heavy titles they looked apart)
    gl = f["glyf"]; moved = {}
    for cp in (0x2C, 0x2E, 0x3A, 0x3B):
        g = cm.get(cp)
        if not g or gl[g].isComposite() or gl[g].numberOfContours <= 0: continue
        adv, lsb = hm[g]; d = lsb - round(lsb * 0.6)
        coords = gl[g].coordinates; coords.translate((-d, 0)); gl[g].recalcBounds(gl)
        hm[g] = (adv - d, lsb - d); moved[g] = d
    for n in f.getGlyphOrder():
        G = gl[n]
        if G.isComposite() and any(c.glyphName in moved for c in G.components):
            for c in G.components:
                if c.glyphName in moved: c.x += moved[c.glyphName]
            G.recalcBounds(gl)
    f["head"].unitsPerEm = upm
    asc, desc = round(ASC * upm), round(DESC * upm)
    hh, os2 = f["hhea"], f["OS/2"]
    hh.ascent, hh.descent, hh.lineGap = asc, -desc, 0
    os2.sTypoAscender, os2.sTypoDescender, os2.sTypoLineGap = asc, -desc, 0
    os2.usWinAscent, os2.usWinDescent = asc, desc
    os2.usWeightClass = weight
    sel = os2.fsSelection & ~(0x01 | 0x20 | 0x40)
    if italic: sel |= 0x01
    if boldbit: sel |= 0x20
    if not italic and not boldbit: sel |= 0x40 if out == "Regular" else 0
    os2.fsSelection = sel | 0x80   # USE_TYPO_METRICS (typo = hhea = win anyway)
    f["head"].macStyle = (1 if boldbit else 0) | (2 if italic else 0)

    # names: TrueFind Sans <style>; the Plus Jakarta Sans copyright and the OFL stay
    name = f["name"]
    ver = name.getDebugName(5).split(";")[0]
    fam = "TrueFind Sans"
    ribbi = style in ("Regular", "Bold", "Italic", "Bold Italic")
    fam1 = fam if ribbi else f"{fam} {style}"
    sub2 = style if ribbi else "Regular"
    ps = f"TrueFindSans-{out}"
    keep = {0, 7, 8, 9, 11, 12, 13, 14}
    name.names = [n for n in name.names if n.nameID in keep]
    for nid, val in [(1, fam1), (2, sub2), (3, f"{ver};TrueFindSans-{out}"), (4, f"{fam} {style}"),
                     (5, f"{ver}; TrueFind Sans 2 (from Plus Jakarta Sans {ver.replace('Version ', '')})"),
                     (6, ps), (16, fam), (17, style)]:
        name.setName(val, nid, 3, 1, 0x409)
        name.setName(val, nid, 1, 0, 0)
    f.save(f"{OUT}/TrueFindSans-{out}.ttf")
    print(out, src, "upm", upm, "asc", asc, "desc", desc, "glyphs", len(f.getGlyphOrder()))
