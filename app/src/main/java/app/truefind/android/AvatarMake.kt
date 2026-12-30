package app.truefind.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.LruCache
import kotlin.math.exp
import kotlin.math.pow

/**
 * A member's own avatar, put together from the app's own 3D friends (owner, 30 Dec 2026: "हर एक अवतार को कस्टमाइज होना चाहिए … हेयर, बाल,
 * मूछ, दाढ़ी, सभी कुछ"; the page is [AvatarPage]). The pieces (assets/truefind/parts) are cut out of the twelve friends' own pictures, so
 * a face stays the friend's face; only the beards and two moustaches are new, in the same clay look. Never draw a face by code here.
 *
 * It is not a picture that is uploaded: "av-" + eleven letters + b / g, kept by the server where a friend's name stands
 * (card_avatar, shop "avatar"; the rule is also in the Truefind repo, shopCatalog.ts). Every phone puts it together itself,
 * wherever a friend's face would show ([TrueFindArt.canonical] knows the letters; [Friend], [PlainFace], [FeedArt], [TK] ask here).
 */
object AvatarMake {
    /** the numbers of the parts; their order never changes and nothing is taken out: the letters are kept by the server */
    data class Look(val girl: Boolean = false, val face: Int = 0, val hair: Int = 0, val hairTone: Int = 0, val beard: Int = 0, val mous: Int = 0, val glass: Int = 0,
                    val top: Int = 0, val topTone: Int = 0, val wear: Int = 0, val bindi: Int = 0, val back: Int = 0) {
        val code: String get() = "av-" + intArrayOf(face, hair, hairTone, beard, mous, glass, top, topTone, wear, bindi, back).joinToString("") { ('a' + it).toString() } + if (girl) "g" else "b"
        /** what is kept: an untouched friend is that friend, with the own picture */
        val name: String get() = (if (girl) TrueFindArt.women else TrueFindArt.men)[face].let { n -> if (of(n) == this) n else code }
    }

    val HAIRS_B = listOf("Wavy", "Side", "Short", "Parted", "Curly", "Swept")
    val HAIRS_G = listOf("Long", "Bun", "Bob", "Braid", "Curls", "Short")
    val BEARDS = listOf("None", "Stubble", "Goatee", "Full")
    val MOUS = listOf("None", "Classic", "Thick", "Curled")
    val GLASSES = listOf("None", "Round", "Big", "Purple", "Black", "Gold")
    val TOPS_B = listOf("Hoodie", "Jacket", "Polo", "Kurta", "Striped", "Sweater")
    val TOPS_G = listOf("T-shirt", "Hoodie", "Polo", "Kurta", "Dungarees", "High neck")
    val PHONES = listOf("None", "Classic", "Black", "Purple", "Red", "Yellow")
    val EARS = listOf("None", "Hoops", "Studs", "Flowers", "Pearls")
    val BINDIS = listOf("None", "Red", "Maroon", "Black", "Pink", "Green")
    private val HAIR_TONES = intArrayOf(0, Ui.c("#1D1B22"), Ui.c("#8C5530"), Ui.c("#B98550"), Ui.c("#7A2E3B"), Ui.c("#8F8C96"), Ui.c("#3E58C4"), Ui.c("#6B3FA8"))
    private val TOP_TONES = intArrayOf(0, Ui.c("#2F78BE"), Ui.c("#D64854"), Ui.c("#2FB0AC"), Ui.c("#F5BE3C"), Ui.c("#3C966E"), Ui.c("#B06AD0"), Ui.c("#4A4760"))
    private val GLASS_TONES = intArrayOf(0, 0, 0, Ui.c("#6C4BFF"), Ui.c("#2C2A34"), Ui.c("#C9963A"))
    private val PHONE_TONES = intArrayOf(0, 0, Ui.c("#3E3B4A"), Ui.c("#7C5CF5"), Ui.c("#D64854"), Ui.c("#F2B93A"))
    private val BINDI_TONES = intArrayOf(0, 0, Ui.c("#6E1428"), Ui.c("#231C22"), Ui.c("#E0408C"), Ui.c("#1F8A5B"))
    /** the friends' own colours, boys then girls */
    val BACKS = intArrayOf(Ui.c("#DCCBFF"), Ui.c("#CFE4FC"), Ui.c("#7ADBD4"), Ui.c("#FBB9DA"), Ui.c("#FFD3B5"), Ui.c("#C8EDA9"), Ui.c("#A9C4FF"), Ui.c("#FFD9B8"), Ui.c("#86E8C8"), Ui.c("#FFE07A"), Ui.c("#F3CDFA"), Ui.c("#FBC4D4"))
    /** the first dot: the part as it is in the friend's picture */
    private val HAIR_OWN = Ui.c("#4A3832")
    private val TOPS_OWN_B = intArrayOf(Ui.c("#A268C1"), Ui.c("#606F9B"), Ui.c("#EF7867"), Ui.c("#767234"), Ui.c("#D8733B"), Ui.c("#D66C35"))
    private val TOPS_OWN_G = intArrayOf(Ui.c("#CD85CF"), Ui.c("#FBA281"), Ui.c("#A2D0AF"), Ui.c("#F8BA52"), Ui.c("#5B82B8"), Ui.c("#BD4053"))
    fun hairDots() = HAIR_TONES.copyOf().also { it[0] = HAIR_OWN }
    fun topDots(l: Look) = TOP_TONES.copyOf().also { it[0] = (if (l.girl) TOPS_OWN_G else TOPS_OWN_B)[l.top] }

    /** a friend as he or she is, in parts */
    fun of(name: String): Look? {
        val b = TrueFindArt.men.indexOf(name); val g = TrueFindArt.women.indexOf(name)
        return when {
            b >= 0 -> Look(false, b, b, top = intArrayOf(0, 1, 5, 2, 3, 4)[b], topTone = if (b == 2) 3 else 0, glass = if (b == 1) 1 else 0, mous = if (b == 3) 1 else 0, wear = if (b == 2) 1 else 0, back = b)
            g >= 0 -> Look(true, g, g, top = g, glass = if (g == 2) 2 else 0, wear = intArrayOf(1, 0, 0, 2, 3, 4)[g], bindi = if (g == 3) 1 else 0, back = 6 + g)
            else -> null
        }
    }

    private val CODE = Regex("av-[a-z]{11}[bg]")
    fun ok(name: String?) = name != null && name.startsWith("av-") && CODE.matches(name)
    /** (a letter a newer app knows and this one does not: the first of its kind) */
    fun look(code: String?): Look? = if (code == null || !ok(code)) null else code.removePrefix("av-").let { c ->
        val g = c[11] == 'g'
        fun n(i: Int, size: Int) = (c[i] - 'a').let { if (it < size) it else 0 }
        Look(g, n(0, 6), n(1, 6), n(2, HAIR_TONES.size), if (g) 0 else n(3, BEARDS.size), if (g) 0 else n(4, MOUS.size), n(5, GLASSES.size), n(6, 6), n(7, TOP_TONES.size),
            n(8, if (g) EARS.size else PHONES.size), if (g) n(9, BINDIS.size) else 0, n(10, BACKS.size))
    }
    /** the letters in "truefind/avatars/av-….jpg"; null for anything else */
    fun codeOf(path: String): String? { val i = path.lastIndexOf('/'); return path.substring(i + 1).substringBeforeLast('.').takeIf { ok(it) } }
    /** test pictures only: everybody on every page wears an own avatar */
    @Volatile var demo = false
    fun demoFor(name: String): String {
        val l = of(name) ?: return name; val i = l.face
        return if (l.girl) l.copy(hair = (i + 2) % 6, hairTone = (i * 3) % 8, glass = if (i % 3 == 1) 5 else 0, top = (i + 1) % 6, topTone = (i + 2) % 8, wear = 1 + i % 4, bindi = i % 3).code
        else l.copy(hair = (i + 1) % 6, hairTone = (i * 2) % 8, beard = (i + 1) % 4, mous = i % 4, glass = if (i % 3 == 0) 1 else 0, top = (i + 2) % 6, topTone = (i + 1) % 8, wear = if (i % 2 == 0) 3 else 0).code
    }
    fun back(code: String): Int = BACKS[look(code)?.back ?: 0]

    /** the frame everybody is put together in; the clothes end at [FOOT] of its height */
    private const val W = 784
    private const val H = 864
    const val FOOT = 1031f / 1080f
    const val WIDE = W / H.toFloat()

    private val busts = object : LruCache<String, Bitmap>(8 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private val pieces = object : LruCache<String, Bitmap>(9 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    /** the avatar page is closed: its pieces go */
    fun rest() = pieces.evictAll()

    private val places: Map<String, IntArray> by lazy {
        val m = HashMap<String, IntArray>()
        Photos.assets!!.open("truefind/parts/parts.txt").bufferedReader().forEachLine { s -> s.split(' ').let { if (it.size == 3) m[it[0]] = intArrayOf(it[1].toInt(), it[2].toInt()) } }
        m
    }
    /** the lower lip of each boy, against the one the moustaches were made for */
    private val LIP = intArrayOf(-5, 6, -14, 0, 3, 11)

    private class Part(val bmp: Bitmap, val x: Float, val y: Float)
    /** one piece ([tone] 0: its own colours); [half]: at half its size, for the small pictures */
    private fun part(name: String, half: Boolean, tone: Int = 0, dy: Int = 0): Part? {
        val at = places[name] ?: return null
        val k = if (half) .5f else 1f
        val key = "$name|$half|$tone"
        val b = pieces.get(key) ?: run {
            val own = pieces.get("$name|$half|0") ?: Photos.assets!!.open("truefind/parts/$name.webp").use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = if (half) 2 else 1 })
            }?.also { pieces.put("$name|$half|0", it) } ?: return null
            if (tone == 0) own else tinted(own, tone, if ("hairback" in name) part(name.replace("hairback", "hair"), half)?.bmp ?: own else own).also { pieces.put(key, it) }
        }
        return Part(b, at[0] * k, (at[1] + dy) * k)
    }
    /** the piece in another colour: its own light and shade stay ([like]: how light this kind is as a whole, the same for hair in front and behind) */
    private fun tinted(b: Bitmap, tone: Int, like: Bitmap): Bitmap {
        val w = b.width; val h = b.height; val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var sum = 0.0; var all = 0.0
        val all0 = if (like === b) px else IntArray(like.width * like.height).also { like.getPixels(it, 0, like.width, 0, 0, like.width, like.height) }
        for (p in all0) { val a = p ushr 24; if (a != 0) { sum += grey(p).toDouble() * a; all += a } }
        val mid = if (all > 0) maxOf(1.0, sum / all) else 128.0
        val rgb = doubleArrayOf(Color.red(tone) / 255.0, Color.green(tone) / 255.0, Color.blue(tone) / 255.0)
        val table = IntArray(256) { g ->
            val t = (g / mid).pow(.92); var o = 0
            for (c in rgb) o = (o shl 8) or ((if (t < 1) c * t else 1 - (1 - c) * exp(-(t - 1) * .42)) * 255 + .5).toInt().coerceIn(0, 255)
            o
        }
        for (i in px.indices) { val a = px[i] and 0xFF000000.toInt(); if (a != 0) px[i] = a or table[grey(px[i])] }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
    private fun grey(p: Int) = (Color.red(p) * 77 + Color.green(p) * 151 + Color.blue(p) * 28) shr 8

    /** the whole frame, nothing behind the person (worker thread) */
    fun whole(l: Look, half: Boolean = false): Bitmap {
        val k = if (half) .5f else 1f
        val out = Bitmap.createBitmap((W * k).toInt(), (H * k).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun put(x: Part?) { if (x != null) c.drawBitmap(x.bmp, x.x, x.y, p) }
        val on = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        /** the soft shade [x] throws on what is drawn in this layer already */
        fun shade(x: Part?, down: Float, blur: Float, much: Float) {
            if (x == null) return
            val d = if (half) 2f else 4f; val m = 8
            val sw = Math.ceil((x.bmp.width / d).toDouble()).toInt() + m * 2; val sh = Math.ceil((x.bmp.height / d).toDouble()).toInt() + m * 2
            val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            Canvas(small).drawBitmap(x.bmp, null, RectF(m.toFloat(), m.toFloat(), m + x.bmp.width / d, m + x.bmp.height / d), p)
            val at = IntArray(2)
            val a = small.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(maxOf(.6f, (blur * .2f - .5f) / .577f), BlurMaskFilter.Blur.NORMAL) }, at)
            val q = Paint(Paint.FILTER_BITMAP_FLAG).apply { color = Color.argb((255 * much).toInt(), 46, 18, 8); xfermode = on }
            val lx = x.x + (at[0] - m) * d; val ly = x.y + (at[1] - m) * d + down * .8f * k
            c.drawBitmap(a, null, RectF(lx, ly, lx + a.width * d, ly + a.height * d), q)
            a.recycle(); small.recycle()
        }
        val s = if (l.girl) "g" else "b"
        fun n(i: Int) = ('a' + i).toString()
        val hairTone = HAIR_TONES[l.hairTone]; val topTone = TOP_TONES[l.topTone]
        val dark = if (topTone == 0) 0 else Color.rgb((Color.red(topTone) * .45f).toInt(), (Color.green(topTone) * .45f).toInt(), (Color.blue(topTone) * .45f).toInt())
        val face = part("${s}_face_${n(l.face)}", half); val body = part("${s}_body_${n(l.top)}", half, topTone); val hair = part("${s}_hair_${n(l.hair)}", half, hairTone)
        put(part("${s}_bodyback_${n(l.top)}", half, dark))
        put(part("${s}_hairback_${n(l.hair)}", half, hairTone))
        var at = c.saveLayer(null, null)
        put(part("${s}_neck_${n(l.face)}", half)); shade(body, -3f, 5f, .25f); shade(face, 14f, 11f, .35f)
        c.restoreToCount(at)
        at = c.saveLayer(null, null)
        put(body); put(part("${s}_bodyfix_${n(l.top)}", half))
        val phones = if (!l.girl && l.wear > 0) part("phones", half, PHONE_TONES[l.wear]) else null
        shade(phones, 8f, 9f, .4f)
        c.restoreToCount(at)
        put(phones)
        at = c.saveLayer(null, null)
        put(face)
        if (l.bindi > 0) put(part("bindi", half, BINDI_TONES[l.bindi]))
        if (!l.girl) {
            if (l.beard > 0) part("beard_${n(l.face)}${n(l.beard)}", half, hairTone).let { if (l.beard > 1) shade(it, 4f, 5f, .3f); put(it) }
            if (l.mous > 0) part("mous_${n(l.mous)}", half, hairTone, LIP[l.face]).let { shade(it, 3f, 3f, .25f); put(it) }
        }
        shade(hair, 7f, 7f, .38f)
        if (l.glass > 0) part(if (l.glass == 1 || l.glass == 5) "glass_round" else "glass_big", half, GLASS_TONES[l.glass]).let { shade(it, 5f, 4f, .3f); put(it) }
        c.restoreToCount(at)
        put(hair); if (l.girl && l.hair == 1) put(part("g_hairfix_b", half))
        if (l.girl && l.wear > 0) put(part("ear_${n(l.wear)}", half))
        return out
    }

    /** the person alone, without empty edges (any thread); do not recycle */
    fun bust(code: String): Bitmap? {
        synchronized(busts) { busts.get(code) }?.let { return it }
        val all = whole(look(code) ?: return null)
        val w = all.width; val h = all.height; val px = IntArray(w * h); all.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var d = -1
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 8) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > d) d = y }
        if (r < l || d < t) return null
        val b = Bitmap.createBitmap(all, l, t, r - l + 1, d - t + 1)
        if (b !== all) all.recycle()
        synchronized(busts) { busts.put(code, b) }
        return b
    }
    /** the person on a full square of the chosen colour, as the friends' pictures are framed (any thread) */
    fun square(code: String, px: Int = 384): Bitmap? {
        val b = bust(code) ?: return null
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(back(code))
        val h = px * .94f; val w = h * b.width / b.height
        c.drawBitmap(b, null, RectF((px - w) / 2f, px * 1.005f - h, (px + w) / 2f, px * 1.005f), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }
}
