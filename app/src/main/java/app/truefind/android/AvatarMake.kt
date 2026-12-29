package app.truefind.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache

/**
 * A member's own avatar, put together from parts (owner, 29 Dec 2026: his pick C "बैंगनी स्टेज" of four avatar pages; the page is
 * [AvatarPage]): face colour, hair, beard or jewellery, glasses, clothes, colours, background. It is not a picture that is
 * uploaded: the parts are twelve letters, "me-" + eight parts + b / g, kept by the server where the name of one of the app's
 * twelve friends stands (card_avatar, shop "avatar"). Every phone draws it itself, wherever a friend's face would show
 * ([TrueFindArt.canonical] knows the letters, [Friend], [PlainFace], [FeedArt] and [TK.homePortrait] ask here).
 */
object AvatarMake {
    data class Look(val skin: Int = 1, val hair: Int = 0, val hairTone: Int = 1, val beard: Int = 0, val glasses: Int = 0, val top: Int = 0, val topTone: Int = 0, val back: Int = 0, val girl: Boolean = false) {
        val code: String get() = "me-" + intArrayOf(skin, hair, hairTone, beard, glasses, top, topTone, back).joinToString("") { ('a' + it).toString() } + if (girl) "g" else "b"
    }

    // (the order never changes and nothing is taken out: the letters are kept by the server)
    val HAIRS = listOf("wave" to "Wavy", "short" to "Short", "curly" to "Curly", "spiky" to "Spiky", "turban" to "Turban", "cap" to "Cap", "bald" to "No hair", "long" to "Long", "bob" to "Bob", "bun" to "Bun", "pony" to "Ponytail")
    val BEARDS = listOf("" to "None", "full" to "Full beard", "stubble" to "Stubble", "goatee" to "Goatee", "mustache" to "Moustache", "hoops" to "Earrings", "bindi" to "Bindi", "both" to "Both")
    val GLASSES = listOf("" to "None", "round" to "Round", "sun" to "Sunglasses")
    val TOPS = listOf("hoodie" to "Hoodie", "tee" to "T-shirt", "kurta" to "Kurta", "jacket" to "Jacket", "shirt" to "Shirt")
    private val SKINS = arrayOf(arrayOf("#FFD9B8", "#F2A978", "#E08E5C"), arrayOf("#F8BE8C", "#E59A5F", "#CF7E45"), arrayOf("#DE9A62", "#BF7540", "#A25E2E"), arrayOf("#A9693D", "#854924", "#6B3A1B"))
    private val HAIR_TONES = arrayOf(arrayOf("#4A4048", "#221C24"), arrayOf("#7C5446", "#45291F"), arrayOf("#E0A650", "#A66B1F"), arrayOf("#B9B7C4", "#7F7C8E"), arrayOf("#A4405E", "#5F1B34"), arrayOf("#6B8BFF", "#3148B5"))
    private val TOP_TONES = arrayOf(arrayOf("#A47CF0", "#6A3BCB"), arrayOf("#FF9F80", "#E46A4C"), arrayOf("#6FCF9F", "#2F8F65"), arrayOf("#6FA8F5", "#2E63BD"), arrayOf("#4B4860", "#211F31"), arrayOf("#FFD36B", "#E59E1F"))
    private val BACKS = arrayOf("#DCCBFF", "#FFD9B8", "#A9E8D3", "#CFE0FF", "#F3CFF7", "#FFE9A8")
    val skinDots = SKINS.map { Ui.c(it[0]) }
    val hairDots = listOf("#2E262B", "#5F4035", "#C2873A", "#96939F", "#7C2A48", "#4B66DB").map { Ui.c(it) }
    val topDots = TOP_TONES.map { Ui.c(it[0]) }
    val backDots = BACKS.map { Ui.c(it) }
    /** the hair and the beard / jewellery a member can pick, the likely ones first */
    fun hairsFor(girl: Boolean) = if (girl) listOf(7, 8, 9, 10, 0, 2, 1, 5) else listOf(1, 0, 2, 3, 4, 5, 6, 7)
    fun beardsFor(girl: Boolean) = if (girl) listOf(0, 5, 6, 7) else listOf(0, 1, 2, 3, 4)
    fun first(girl: Boolean) = if (girl) Look(hair = 7, hairTone = 0, beard = 5, top = 0, topTone = 1, back = 1, girl = true) else Look(hair = 1, hairTone = 0, beard = 0, topTone = 1, back = 0)

    private val CODE = Regex("me-[a-d][a-k][a-f][a-h][a-c][a-e][a-f][a-f][bg]")
    fun ok(name: String?) = name != null && name.startsWith("me-") && CODE.matches(name)
    fun look(code: String?): Look? = if (code == null || !ok(code)) null else code.removePrefix("me-").let { c -> Look(c[0] - 'a', c[1] - 'a', c[2] - 'a', c[3] - 'a', c[4] - 'a', c[5] - 'a', c[6] - 'a', c[7] - 'a', c[8] == 'g') }
    /** the letters in "truefind/avatars/me-….jpg"; null for anything else */
    fun codeOf(path: String): String? { val i = path.lastIndexOf('/'); return path.substring(i + 1).substringBeforeLast('.').takeIf { ok(it) } }
    fun back(code: String): Int = backDots[look(code)?.back ?: 0]

    private const val W = 200f
    private const val H = 220f
    private val busts = object : LruCache<String, Bitmap>(6 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    /** the person alone, nothing behind (any thread); do not recycle */
    fun bust(code: String, w: Int = 480): Bitmap? {
        val key = "$code|$w"
        synchronized(busts) { busts.get(key) }?.let { return it }
        val l = look(code) ?: return null
        val b = Bitmap.createBitmap(w, Math.round(w * H / W), Bitmap.Config.ARGB_8888)
        Svg.once(svg(l)).draw(Canvas(b), 0f, 0f, b.width.toFloat(), b.height.toFloat())
        synchronized(busts) { busts.put(key, b) }
        return b
    }
    /** the person on a full square of the chosen colour, as the friends' pictures are framed (any thread) */
    fun square(code: String, px: Int = 384): Bitmap? {
        val b = bust(code) ?: return null
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(back(code))
        val u = px / 200f
        c.drawBitmap(b, null, RectF(10f * u, 12f * u, 190f * u, 210f * u), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }
    /** nothing round the person: the picture's empty edges go (any thread) */
    fun trimmed(code: String): Bitmap? = bust(code)?.let { b ->
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        var l = b.width; var t = b.height; var r = -1; var d = -1
        for (y in 0 until b.height) for (x in 0 until b.width) if ((px[y * b.width + x] ushr 24) > 8) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > d) d = y }
        if (r < l || d < t) null else Bitmap.createBitmap(b, l, t, r - l + 1, d - t + 1)
    }

    /** the parts as a drawing, 200 × 220 */
    fun svg(l: Look): String {
        val (s, sd, sl) = SKINS[l.skin]; val (h, hd) = HAIR_TONES[l.hairTone]; val (t, td) = TOP_TONES[l.topTone]
        val hair = HAIRS[l.hair].first; val beard = BEARDS[l.beard].first; val glasses = GLASSES[l.glasses].first; val top = TOPS[l.top].first
        val o = StringBuilder()
        fun grad(id: String, a: String, b: String, cx: Float, cy: Float, r: Float) = o.append("<radialGradient id=\"$id\" cx=\"$cx\" cy=\"$cy\" r=\"$r\"><stop offset=\"0\" stop-color=\"$a\"/><stop offset=\"1\" stop-color=\"$b\"/></radialGradient>")
        o.append("<svg viewBox=\"0 0 200 220\"><defs>")
        grad("s", s, sd, .42f, .3f, .95f); grad("h", h, hd, .4f, .2f, .9f); grad("t", t, td, .45f, .1f, 1f)
        o.append("</defs>")
        val hf = "url(#h)"; val sf = "url(#s)"; val tf = "url(#t)"
        fun p(d: String, fill: String, more: String = "") = o.append("<path d=\"$d\" fill=\"$fill\" $more/>")
        fun line(d: String, color: String, w: Float, more: String = "") = o.append("<path d=\"$d\" fill=\"none\" stroke=\"$color\" stroke-width=\"$w\" stroke-linecap=\"round\" $more/>")
        fun dot(x: Float, y: Float, r: Float, fill: String, more: String = "") = o.append("<circle cx=\"$x\" cy=\"$y\" r=\"$r\" fill=\"$fill\" $more/>")
        fun oval(x: Float, y: Float, rx: Float, ry: Float, fill: String, more: String = "") = o.append("<ellipse cx=\"$x\" cy=\"$y\" rx=\"$rx\" ry=\"$ry\" fill=\"$fill\" $more/>")
        // behind the head
        when (hair) {
            "long" -> p("M100 18C44 16 38 66 40 104C41 138 28 160 40 178C56 196 78 184 82 168L120 168C124 186 148 194 162 178C172 160 159 138 160 104C162 62 154 20 100 18Z", hf)
            "bob" -> p("M100 20C44 20 36 68 38 104C39 126 36 140 48 146C66 152 74 140 76 130L124 130C126 140 134 152 152 146C164 140 161 126 162 104C164 68 156 20 100 20Z", hf)
            "bun" -> { dot(100f, 19f, 18f, hf); p("M100 26C52 26 44 66 48 98L152 98C156 66 148 26 100 26Z", hf) }
            "pony" -> p("M140 50C176 46 184 90 172 128C168 142 156 146 154 132C158 108 152 88 138 80Z", hf)
        }
        // body
        p("M84 134H116V166C116 178 84 178 84 166Z", sd)
        p("M22 220C22 184 46 170 78 164C88 176 112 176 122 164C154 170 178 184 178 220Z", tf)
        when (top) {
            "hoodie" -> {
                p("M64 168C64 152 80 146 88 150C92 166 108 166 112 150C120 146 136 152 136 168C128 184 112 192 100 192S72 184 64 168Z", td)
                p("M70 168C72 158 80 154 86 156C92 172 108 172 114 156C120 154 128 158 130 168C122 180 110 186 100 186S78 180 70 168Z", tf)
                line("M88 184v20M112 184v20", "#FFF3DF", 5f)
            }
            "tee" -> line("M76 164C84 182 116 182 124 164", td, 6f)
            "kurta" -> { p("M80 160L100 176L120 160L126 170L104 190V220H96V190L74 170Z", td); dot(100f, 198f, 3f, "#FFE3A8"); dot(100f, 211f, 3f, "#FFE3A8") }
            "jacket" -> { p("M78 162L100 220L122 162C126 166 130 170 134 172L118 220H82L66 172C70 170 74 166 78 162Z", td); p("M84 168L100 214L116 168C110 176 90 176 84 168Z", "#FFFFFF") }
            "shirt" -> { p("M78 160L100 180L88 192L70 172ZM122 160L100 180L112 192L130 172Z", t, "stroke=\"$td\" stroke-width=\"2\" stroke-linejoin=\"round\""); line("M100 184V220", td, 2.4f) }
        }
        // head
        oval(54f, 96f, 11f, 14f, sd); oval(146f, 96f, 11f, 14f, sd)
        p("M56 88C56 52 74 38 100 38S144 52 144 88C144 128 126 150 100 150S56 128 56 88Z", sf)
        val blush = if (l.girl) ".32" else ".20"
        oval(72f, 112f, 9f, 6f, "#FF7F6B", "opacity=\"$blush\""); oval(128f, 112f, 9f, 6f, "#FF7F6B", "opacity=\"$blush\"")
        val full = "M56 96C58 134 78 154 100 154S142 134 144 96C140 108 134 112 126 113C116 108 108 109 100 112C92 109 84 108 74 113C66 112 60 108 56 96Z"
        when (beard) {
            "full" -> { p(full, hf); p("M84 121C92 131 108 131 116 121C108 117 92 117 84 121Z", sl) }
            "stubble" -> p(full, hd, "opacity=\".30\"")
            "goatee" -> { p("M82 113C90 107 110 107 118 113C121 134 112 152 100 152S79 134 82 113Z", hf); p("M87 121C94 129 106 129 113 121C106 117 94 117 87 121Z", sl) }
            "mustache" -> p("M100 110C92 105 80 107 75 116C84 119 94 119 100 116C106 119 116 119 125 116C120 107 108 105 100 110Z", hf)
        }
        if (beard != "full" && beard != "goatee") { val y = if (beard == "mustache") 126 else 122; line("M88 ${y}C94 ${y + 7} 106 ${y + 7} 112 $y", if (l.girl) "#C23B52" else "#7A3526", if (l.girl) 4.2f else 3.6f) }
        // eyes, brows, nose
        for (x in floatArrayOf(80f, 120f)) { oval(x, 93f, 5.2f, 8f, "#17131C"); dot(x + 2f, 90f, 1.8f, "#FFFFFF") }
        if (l.girl) line("M75.500 88.500L70.500 85M76 86L72.500 81.500M124.500 88.500L129.500 85M124 86L127.500 81.500", "#17131C", 2f)
        line("M70 77C75 72 83 72 88 75M112 75C117 72 125 72 130 77", hd, if (l.girl) 3.6f else 5f)
        oval(100f, 106f, 6f, 4.6f, sl, "opacity=\".55\""); oval(98.5f, 104.5f, 4f, 2.8f, s)
        when (glasses) {
            "round" -> {
                for (x in floatArrayOf(79f, 121f)) dot(x, 94f, 17f, "#FFFFFF", "fill-opacity=\".18\" stroke=\"#8E2F55\" stroke-width=\"4.5\"")
                line("M96 92C98 90 102 90 104 92M62 90L52 88M138 90L148 88", "#8E2F55", 4.5f)
            }
            "sun" -> {
                p("M60 84H98V94C98 106 90 110 79 110S60 106 60 94ZM102 84H140V94C140 106 132 110 121 110S102 106 102 94Z", "#17131C")
                line("M60 86H140M60 88L50 87M140 88L150 87", "#17131C", 5f); line("M67 90L77 90M109 90L119 90", "#FFFFFF", 3f, "stroke-opacity=\".5\"")
            }
        }
        // hair in front
        when (hair) {
            "wave" -> { p("M52 92C42 62 54 26 92 22C124 12 154 30 154 62C154 76 150 86 147 92C146 78 142 68 134 60C116 70 90 70 76 58C64 66 58 78 52 92Z", hf); line("M70 46C84 32 108 30 122 40", h, 5f, "opacity=\".7\"") }
            "curly" -> for (q in CURLS) dot(q[0], q[1], q[2], hf)
            "short" -> p("M54 86C48 48 72 26 100 26S152 48 146 86C143 72 138 62 130 58C110 52 90 52 70 58C62 62 57 72 54 86Z", hf)
            "spiky" -> p("M53 86C50 70 52 56 58 48L54 34L70 38L74 20L90 30L102 12L112 28L130 18L132 36L148 32L143 50C149 60 150 72 147 86C143 72 138 64 130 60C110 54 90 54 70 60C62 64 57 72 53 86Z", hf)
            "long", "bob" -> p("M50 104C46 60 64 30 100 30S154 60 150 104C146 80 138 66 122 56C108 68 78 72 62 72C56 82 53 92 50 104Z", hf)
            "bun" -> { p("M50 100C46 58 66 32 100 32S154 58 150 100C146 78 134 62 100 52C66 62 54 78 50 100Z", hf); line("M84 28C94 34 106 34 116 28", "#FF8A6B", 7f) }
            "pony" -> p("M50 96C46 54 68 28 100 28S154 54 150 96C146 76 136 62 118 54C96 66 72 66 60 74C56 80 53 88 50 96Z", hf)
            "turban" -> { p("M48 78C42 36 70 12 102 12S160 36 152 78C140 62 122 54 102 44C82 54 60 62 48 78Z", hf); line("M52 66C74 52 90 40 102 22M148 66C132 54 116 46 106 34M60 40C78 36 92 28 100 16", hd, 3f, "opacity=\".7\"") }
            "bald" -> line("M72 52C80 44 92 41 100 41", "#FFFFFF", 5f, "stroke-opacity=\".5\"")
            "cap" -> { p("M50 76C46 40 70 22 100 22S154 40 150 76C120 66 80 66 50 76Z", tf); p("M50 76C80 64 128 64 152 74C172 78 178 86 170 88C140 80 90 80 50 82Z", td) }
        }
        if (beard == "bindi" || beard == "both") dot(100f, 77f, 3.2f, "#C2183F")
        if (beard == "hoops" || beard == "both") for (x in floatArrayOf(52f, 148f)) dot(x, 117f, 6.5f, "none", "stroke=\"#F2B632\" stroke-width=\"3.4\"")
        return o.append("</svg>").toString()
    }
    private val CURLS = arrayOf(floatArrayOf(58f, 66f, 15f), floatArrayOf(66f, 48f, 16f), floatArrayOf(82f, 36f, 17f), floatArrayOf(101f, 31f, 18f), floatArrayOf(120f, 36f, 17f), floatArrayOf(135f, 48f, 16f), floatArrayOf(143f, 66f, 15f),
        floatArrayOf(80f, 52f, 13f), floatArrayOf(100f, 48f, 14f), floatArrayOf(120f, 52f, 13f), floatArrayOf(54f, 82f, 9f), floatArrayOf(147f, 82f, 9f))
}
