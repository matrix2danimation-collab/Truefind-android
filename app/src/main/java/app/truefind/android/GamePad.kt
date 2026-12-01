package app.truefind.android

import android.graphics.Color

/**
 * The white game pad (owner, 1 Dec): white body like an Xbox pad, black + (D-pad), two white sticks and four
 * face buttons green · yellow · red · white. The SAME drawing is the round Games button's icon (NavBar), the big
 * pad of the Games button's opening (GamesIntro) and the pad in the Games page's Top Games card (GamesHub), so the
 * pad that flies in looks like it sticks right where the card's pad is.
 */
object GamePad {
    /** the pad's own box (viewBox 0 0 200 145) */
    const val VB_W = 200f
    const val VB_H = 145f

    private const val DEFS = """<defs>
<linearGradient id="gpb" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset=".6" stop-color="#eef0f5"/><stop offset="1" stop-color="#c9ccd6"/></linearGradient>
<radialGradient id="gph" cx=".35" cy=".25" r=".6"><stop offset="0" stop-color="#ffffff" stop-opacity=".95"/><stop offset="1" stop-color="#ffffff" stop-opacity="0"/></radialGradient>
<linearGradient id="gpd" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#474b55"/><stop offset="1" stop-color="#0b0d10"/></linearGradient>
<radialGradient id="gps" cx=".4" cy=".35" r=".7"><stop offset="0" stop-color="#ffffff"/><stop offset="1" stop-color="#cfd2db"/></radialGradient>
<radialGradient id="gpG" cx=".35" cy=".3" r=".75"><stop offset="0" stop-color="#7dff9a"/><stop offset="1" stop-color="#109a3a"/></radialGradient>
<radialGradient id="gpY" cx=".35" cy=".3" r=".75"><stop offset="0" stop-color="#fff38a"/><stop offset="1" stop-color="#d9a400"/></radialGradient>
<radialGradient id="gpR" cx=".35" cy=".3" r=".75"><stop offset="0" stop-color="#ff8a8a"/><stop offset="1" stop-color="#c81e1e"/></radialGradient>
<radialGradient id="gpW" cx=".35" cy=".3" r=".75"><stop offset="0" stop-color="#ffffff"/><stop offset="1" stop-color="#bfc3cc"/></radialGradient></defs>"""

    /** the outline of the body (also the card's shadow) */
    const val BODY = "M60 22C40 22 28 30 24 48L10 104C6 124 22 136 38 128L64 106C70 101 76 100 84 100H116C124 100 130 101 136 106L162 128C178 136 194 124 190 104L176 48C172 30 160 22 140 22Z"

    private const val PARTS = """<path d="$BODY" fill="url(#gpb)" stroke="#b9bdc8" stroke-width="1.5"/>
<path d="M60 26C44 26 33 33 29 48L24 70C60 50 140 50 176 70L171 48C167 33 156 26 140 26Z" fill="url(#gph)"/>
<path d="M53 38h10v12h12v10H63v12H53V60H41V50h12Z" fill="url(#gpd)" stroke="#000000" stroke-width=".8"/>
<circle cx="142" cy="42" r="7" fill="url(#gpY)" stroke="#8a6a00" stroke-width=".6"/>
<circle cx="155" cy="55" r="7" fill="url(#gpR)" stroke="#7a1010" stroke-width=".6"/>
<circle cx="142" cy="68" r="7" fill="url(#gpG)" stroke="#0a5a22" stroke-width=".6"/>
<circle cx="129" cy="55" r="7" fill="url(#gpW)" stroke="#8d929e" stroke-width=".8"/>
<rect x="86" y="50" width="10" height="5" rx="2.5" fill="#383b44"/><rect x="104" y="50" width="10" height="5" rx="2.5" fill="#383b44"/>
<circle cx="100" cy="36" r="6" fill="url(#gps)" stroke="#a9adb8" stroke-width=".8"/>
<circle cx="78" cy="82" r="14" fill="#9fa3ae"/><circle cx="78" cy="81" r="10.5" fill="url(#gps)" stroke="#8d929e" stroke-width=".8"/><circle cx="78" cy="81" r="5" fill="none" stroke="#c4c8d1" stroke-width="1"/>
<circle cx="122" cy="82" r="14" fill="#9fa3ae"/><circle cx="122" cy="81" r="10.5" fill="url(#gps)" stroke="#8d929e" stroke-width=".8"/><circle cx="122" cy="81" r="5" fill="none" stroke="#c4c8d1" stroke-width="1"/>"""

    /** the pad with its soft ground shadow (the big pad of the opening) */
    const val SVG = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 145">$DEFS
<ellipse cx="100" cy="138" rx="74" ry="6" fill="#000000" opacity=".14"/>$PARTS</svg>"""

    /** the pad alone (the round button's icon, on purple) */
    const val ICON = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 145">$DEFS$PARTS</svg>"""

    // ── the Top Games card's pad: the same pad, in the card's old picture box (44 × 36 → 200 × 164) with its heart and sparkles ──
    const val CARD_VB_X = 0f
    const val CARD_VB_Y = -9f
    const val CARD_VB_W = 200f
    const val CARD_VB_H = 164f
    /** where the pad sits in the card picture (viewBox units): its left, top and scale */
    const val CARD_PAD_X = 24.2f
    const val CARD_PAD_Y = 22.9f
    const val CARD_PAD_S = 0.756f
    private const val SPARK = "M0-1C.12-.12.12-.12 1 0 .12.12.12.12 0 1-.12.12-.12.12-1 0-.12-.12-.12-.12 0-1Z"
    private const val HEART = "M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"
    const val CARD = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 -9 200 164">$DEFS
<g transform="translate(24.2 22.9) scale(.756)">$PARTS</g>
<path d="$HEART" transform="translate(151.8 11) scale(1.23) rotate(14 12 12)" fill="#ff7ab0"/>
<path d="$SPARK" transform="translate(15.5 16.5) scale(8.6)" fill="#ffd877"/>
<path d="$SPARK" transform="translate(183.6 112) scale(6.4)" fill="#ffffff" opacity=".9"/>
<path d="$SPARK" transform="translate(43.6 135) scale(4.5)" fill="#c3b6ff" opacity=".9"/></svg>"""
    /** the card pad's drop shadow (the body only) */
    const val CARD_SHADOW = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 -9 200 164"><g transform="translate(24.2 22.9) scale(.756)"><path d="$BODY" fill="#000000"/></g></svg>"""

    /** the four face buttons (pad box units) and the light each gives when it is pressed: green, yellow, red, white */
    val FACE = arrayOf(floatArrayOf(142f, 68f), floatArrayOf(142f, 42f), floatArrayOf(155f, 55f), floatArrayOf(129f, 55f))
    val LIGHT = intArrayOf(Color.rgb(77, 255, 122), Color.rgb(255, 225, 77), Color.rgb(255, 77, 77), Color.WHITE)
}
