package app.truefind.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import kotlin.math.exp
import kotlin.math.pow

/**
 * A member's own avatar, put together from the app's own 3D friends (owner, 30 Dec 2026: "हर एक अवतार को कस्टमाइज होना चाहिए … हेयर, बाल,
 * मूछ, दाढ़ी, सभी कुछ"; the page is [AvatarPage]). The pieces (assets/truefind/parts) are cut out of the twelve friends' own pictures, so
 * a face stays the friend's face. Only what the twelve wear already: no beard and no other new piece (owner, 30 Dec 2026, 15:52:
 * "किसी पर नया बियर्ड का डिजाइन नहीं लेके आना, जो भी फिलहाल है उसी के ऊपर करना है"). Never draw a face by code here.
 *
 * ONLY WHAT WAS CHANGED CHANGES (owner, 1 Jan 2027, two films: a tap on another background made the face, the neck and the
 * clothes jump): the pieces are laid at the size and height of this very friend ([HEAD_AT], [BODY_AT]), and everything that was
 * not touched is the friend's own picture itself ([whole]). Never show the pieces beside the picture without this.
 *
 * It is not a picture that is uploaded: "av-" + eleven letters + b / g, kept by the server where a friend's name stands
 * (card_avatar, shop "avatar"; the rule is also in the Truefind repo, shopCatalog.ts). Every phone puts it together itself,
 * wherever a friend's face would show ([TrueFindArt.canonical] knows the letters; [Friend], [PlainFace], [FeedArt], [TK] ask here).
 */
object AvatarMake {
    /** the numbers of the parts; their order never changes and nothing is taken out: the letters are kept by the server */
    data class Look(val girl: Boolean = false, val face: Int = 0, val hair: Int = 0, val hairTone: Int = 0, val mous: Int = 0, val glass: Int = 0,
                    val top: Int = 0, val topTone: Int = 0, val wear: Int = 0, val bindi: Int = 0, val back: Int = 0) {
        val code: String get() = "av-" + intArrayOf(face, hair, hairTone, 0, mous, glass, top, topTone, wear, bindi, back).joinToString("") { ('a' + it).toString() } + if (girl) "g" else "b"
        /** what is kept: an untouched friend is that friend, with the own picture */
        val name: String get() = (if (girl) TrueFindArt.women else TrueFindArt.men)[face].let { n -> if (of(n) == this) n else code }
    }

    val HAIRS_B = listOf("Wavy", "Side", "Short", "Parted", "Curly", "Swept")
    val HAIRS_G = listOf("Long", "Bun", "Bob", "Braid", "Curls", "Short")
    val MOUS = listOf("None", "Moustache")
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
        Look(g, n(0, 6), n(1, 6), n(2, HAIR_TONES.size), if (g) 0 else n(4, MOUS.size), n(5, GLASSES.size), n(6, 6), n(7, TOP_TONES.size),
            n(8, if (g) EARS.size else PHONES.size), if (g) n(9, BINDIS.size) else 0, n(10, BACKS.size))
    }
    /** the letters in "truefind/avatars/av-….jpg"; null for anything else */
    fun codeOf(path: String): String? { val i = path.lastIndexOf('/'); return path.substring(i + 1).substringBeforeLast('.').takeIf { ok(it) } }
    /** test pictures only: everybody on every page wears an own avatar */
    @Volatile var demo = false
    fun demoFor(name: String): String {
        val l = of(name) ?: return name; val i = l.face
        return if (l.girl) l.copy(hair = (i + 2) % 6, hairTone = (i * 3) % 8, glass = if (i % 3 == 1) 5 else 0, top = (i + 1) % 6, topTone = (i + 2) % 8, wear = 1 + i % 4, bindi = i % 3).code
        else l.copy(hair = (i + 1) % 6, hairTone = (i * 2) % 8, mous = i % 2, glass = if (i % 3 == 0) 1 else 0, top = (i + 2) % 6, topTone = (i + 1) % 8, wear = if (i % 2 == 0) 3 else 0).code
    }
    fun back(code: String): Int = BACKS[look(code)?.back ?: 0]

    // (the fourth letter is free: always 'a')
    /** the frame everybody is put together in; the clothes end at [FOOT] of its height. [ROOM]: over it, for the bun on a high head */
    private const val W = 784
    private const val ROOM = 32
    const val H = 864 + ROOM
    private const val FLOOR = 1031f / 1080f * 864f
    const val FOOT = (FLOOR + ROOM) / H
    const val WIDE = W / H.toFloat()
    /** how the pieces lie on each friend's own picture (size, right, down; boys then girls), measured against the pictures */
    private val HEAD_AT = floatArrayOf(
        0.9988f, 0.46f, -16.07f, 0.9978f, 1.07f, -20.65f, 0.9977f, 1.12f, 33.55f, 0.9987f, 0.77f, -5.38f, 0.9987f, 0.73f, -50.57f, 0.9984f, 0.85f, -51.93f,
        0.9955f, 1.37f, 5.12f, 0.9987f, 0.62f, 54.92f, 0.9974f, 1.2f, 67.51f, 0.9763f, 4.66f, 44.82f, 0.9989f, 0.86f, -32.57f, 0.9978f, 1.02f, 12.47f)
    private val BODY_AT = floatArrayOf(
        1.0351f, -13.5f, -28.19f, 0.9657f, 11.76f, 21.23f, 0.8796f, 47.32f, 99.23f, 0.9708f, 7.96f, 23.93f, 1.0566f, -22.09f, -45.76f, 1.056f, -24.1f, -46.37f,
        0.8855f, 49.82f, 93.45f, 0.9634f, 14.95f, 24.16f, 0.882f, 43.69f, 97.33f, 0.9356f, 19.85f, 53.29f, 0.9907f, 19.76f, 3.65f, 0.9489f, 20.8f, 42.29f)
    /** every neck about as long as the next (owner, 2 Jan 2027: "कोई लंबी नाड़ वाला … किसी की छोटी नाड़"): how much higher other clothes
     *  are worn by each friend, and where their collar lies in the frame (friends down, clothes across) */
    private val RISE = intArrayOf(
        0, 9, 2, -5, -1, -1,
        4, 7, 5, 2, 4, 4,
        0, -2, 0, 0, 0, 0,
        3, 6, 4, 0, 2, 2,
        14, 24, 16, 7, 12, 12,
        12, 23, 14, 6, 11, 11,
        39, 36, 38, 37, 19, 16,
        -3, -7, -4, -6, -3, -34,
        -3, -6, -4, -5, -3, -26,
        20, 16, 18, 16, -1, -9,
        60, 55, 60, 55, 41, 27,
        39, 34, 37, 35, 19, 9)
    private val COLLAR = intArrayOf(
        662, 697, 666, 620, 658, 658,
        664, 692, 668, 627, 662, 662,
        686, 708, 688, 652, 684, 684,
        670, 699, 674, 632, 668, 668,
        658, 695, 663, 616, 654, 654,
        657, 694, 662, 614, 654, 654,
        728, 690, 708, 710, 752, 626,
        714, 672, 694, 694, 738, 601,
        730, 690, 710, 712, 753, 627,
        723, 683, 702, 704, 747, 614,
        712, 671, 693, 691, 737, 596,
        722, 680, 701, 702, 746, 611)
    /** the neck begins here, under the jaw (so that no corner of it looks out beside a slim chin) */
    private val NECK_AT = intArrayOf(555, 535, 579, 547, 534, 505, 550, 592, 604, 566, 492, 548)
    /** how much lower than the others this friend's face is, as a part of the frame's height */
    fun lift(l: Look) = HEAD_AT[(l.face + if (l.girl) 6 else 0) * 3 + 2] / H

    private val busts = object : LruCache<String, Bitmap>(8 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private val pieces = object : LruCache<String, Bitmap>(9 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    /** the avatar page is closed: its pieces go */
    fun rest() { pieces.evictAll(); synchronized(bases) { bases.clear() } }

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
            if (tone == 0) own else tinted(own, tone, if ("back_" in name || "_lock_" in name) part(name.replace("back_", "_").replace("_lock_", "_hair_"), half)?.bmp ?: own else own).also { pieces.put(key, it) }
        }
        return Part(b, at[0] * k, (at[1] + dy) * k)
    }
    /** the piece in another colour: its own light and shade stay ([like]: how light this kind is as a whole, the same for hair and clothes in front and behind) */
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

    /** long hair of another friend: under the chin it is drawn a little shorter or longer, so that its end is whole on this one */
    private fun bent(x: Part?, k: Float, foot: Float, reach: Float): Part? {
        if (x == null) return null
        val cut = BEND * k - x.y; val h = x.bmp.height
        if (cut <= 0 || cut >= h) return x
        val s = (foot - BEND) / (reach - BEND)
        val tall = Math.ceil((cut + (h - cut) * s).toDouble()).toInt()
        val out = Bitmap.createBitmap(x.bmp.width, tall, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); val p = Paint(Paint.FILTER_BITMAP_FLAG); val w = x.bmp.width; val at = cut.toInt()
        c.drawBitmap(x.bmp, Rect(0, 0, w, at), Rect(0, 0, w, at), p)
        c.drawBitmap(x.bmp, Rect(0, at, w, h), RectF(0f, at.toFloat(), w.toFloat(), at + (h - at) * s), p)
        return Part(out, x.x, x.y)
    }
    private const val BEND = 560f

    /** a look made of pieces, with small maps (a quarter of the frame) of what is where */
    private class Made(val bmp: Bitmap, val small: IntArray, val cloth: IntArray, val face: IntArray, val box: BooleanArray)
    private const val MW = W / 4
    private const val MH = H / 4

    private fun made(l: Look, half: Boolean): Made {
        val k = if (half) .5f else 1f
        val out = Bitmap.createBitmap((W * k).toInt(), (H * k).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.clipRect(0f, 0f, W * k, (FLOOR + ROOM) * k)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val who = (l.face + if (l.girl) 6 else 0) * 3
        fun lay(a: FloatArray) = Matrix().apply { setScale(a[who], a[who]); postTranslate(a[who + 1] * k, (a[who + 2] + ROOM) * k) }
        val head = lay(HEAD_AT); val body = lay(BODY_AT)
        // (the friend in the own clothes and hair stands as in the picture; else the clothes are fitted to this neck: a little
        // taller and wider, their foot where it was)
        val was = of((if (l.girl) TrueFindArt.women else TrueFindArt.men)[l.face])!!
        val rise = if (l.top == was.top && l.hair == was.hair) 0 else RISE[who * 2 + l.top]
        if (rise != 0) {
            val foot = FLOOR + ROOM; val tall = foot - COLLAR[who * 2 + l.top]; val z = (tall + rise) / tall
            body.postScale(1 + maxOf(z - 1, 0f) * .3f, z, (393 * BODY_AT[who] + BODY_AT[who + 1]) * k, foot * k)
        }
        fun Canvas.on(m: Matrix, draw: Canvas.() -> Unit) { val at = save(); concat(m); draw(); restoreToCount(at) }
        fun put(x: Part?, m: Matrix) { if (x != null) c.on(m) { drawBitmap(x.bmp, x.x, x.y, p) } }
        val atop = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        /** the soft shade [x] throws on what is drawn in this layer already */
        fun shade(x: Part?, m: Matrix, down: Float, blur: Float, much: Float) {
            if (x == null) return
            val d = if (half) 2f else 4f; val e = 8
            val sw = Math.ceil((x.bmp.width / d).toDouble()).toInt() + e * 2; val sh = Math.ceil((x.bmp.height / d).toDouble()).toInt() + e * 2
            val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            Canvas(small).drawBitmap(x.bmp, null, RectF(e.toFloat(), e.toFloat(), e + x.bmp.width / d, e + x.bmp.height / d), p)
            val at = IntArray(2)
            val a = small.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(maxOf(.6f, (blur * .2f - .5f) / .577f), BlurMaskFilter.Blur.NORMAL) }, at)
            val q = Paint(Paint.FILTER_BITMAP_FLAG).apply { color = Color.argb((255 * much).toInt(), 46, 18, 8); xfermode = atop }
            val lx = x.x + (at[0] - e) * d; val ly = x.y + (at[1] - e) * d + down * .8f * k
            c.on(m) { drawBitmap(a, null, RectF(lx, ly, lx + a.width * d, ly + a.height * d), q) }
            a.recycle(); small.recycle()
        }
        val s = if (l.girl) "g" else "b"
        fun n(i: Int) = ('a' + i).toString()
        val hairTone = HAIR_TONES[l.hairTone]; val topTone = TOP_TONES[l.topTone]
        val face = part("${s}_face_${n(l.face)}", half)
        val hair = part("${s}_hair_${n(l.hair)}", half, hairTone); var hairBack = part("${s}_hairback_${n(l.hair)}", half, hairTone)
        // (the part that falls over the clothes goes under the chin, so a collar is never cut by it)
        var lock = part("${s}_lock_${n(l.hair)}", half, hairTone)
        // (how far down this hair reaches, in the whole frame's own numbers)
        val reach = maxOf(lock?.let { it.y + it.bmp.height } ?: 0f, hairBack?.let { it.y + it.bmp.height } ?: 0f) / k
        if (l.girl && reach > 640 && l.hair != l.face) {
            val foot = (FLOOR - HEAD_AT[who + 2]) / HEAD_AT[who]
            lock = bent(lock, k, foot, reach); hairBack = bent(hairBack, k, foot, reach)
        }
        val neck = part("${s}_neck_${n(l.face)}${n(l.top)}", half); val top = part("${s}_body_${n(l.top)}", half, topTone); val topBack = part("${s}_bodyback_${n(l.top)}", half, topTone)
        val wears = !l.girl && l.wear > 0
        val phones = if (wears) part("phones", half, PHONE_TONES[l.wear]) else null; val phonesBack = if (wears) part("phonesback", half) else null
        put(topBack, body); put(hairBack, head); put(phonesBack, body)
        var at = c.saveLayer(null, null)
        // (the neck belongs to the clothes: each opening keeps the neck it was made for, in the face's own skin colour)
        c.save(); c.clipRect(0f, NECK_AT[who / 3] * k, W * k, H * k); put(neck, body); c.restore()
        shade(face, head, 14f, 11f, .32f); shade(lock, head, 4f, 9f, .25f)
        c.restoreToCount(at)
        at = c.saveLayer(null, null)
        put(top, body); put(part("${s}_bodyfix_${n(l.top)}", half), body)
        shade(phones, body, 8f, 9f, .4f); shade(face, head, 10f, 10f, .22f); shade(lock, head, 4f, 9f, .3f)
        c.restoreToCount(at)
        put(phones, body); put(lock, head)
        val box = BooleanArray(MW * MH)
        fun mark(x: Part?) {
            if (x == null) return
            val r = RectF(x.x, x.y, x.x + x.bmp.width, x.y + x.bmp.height); head.mapRect(r)
            val f = 4 * k
            for (yy in (r.top / f).toInt().coerceIn(0, MH - 1)..(r.bottom / f).toInt().coerceIn(0, MH - 1)) for (xx in (r.left / f).toInt().coerceIn(0, MW - 1)..(r.right / f).toInt().coerceIn(0, MW - 1)) box[yy * MW + xx] = true
        }
        at = c.saveLayer(null, null)
        put(face, head)
        if (l.bindi > 0) part("bindi", half, BINDI_TONES[l.bindi]).let { put(it, head); mark(it) }
        if (!l.girl && l.mous > 0) part("mous_${n(l.mous)}", half, hairTone, LIP[l.face]).let { shade(it, head, 3f, 3f, .25f); put(it, head); mark(it) }
        shade(hair, head, 7f, 7f, .38f)
        if (l.glass > 0) part(if (l.glass == 1 || l.glass == 5) "glass_round" else "glass_big", half, GLASS_TONES[l.glass]).let { shade(it, head, 5f, 4f, .3f); put(it, head); mark(it) }
        c.restoreToCount(at)
        put(hair, head); if (l.girl && l.hair == 1) put(part("g_hairfix_b", half), head)
        if (l.girl && l.wear > 0) put(part("ear_${n(l.wear)}", half), head)

        fun map(draw: Canvas.() -> Unit): IntArray {
            val m = Bitmap.createBitmap(MW, MH, Bitmap.Config.ARGB_8888)
            Canvas(m).apply { scale(.25f / k, .25f / k); draw() }
            return IntArray(MW * MH).also { m.getPixels(it, 0, MW, 0, 0, MW, MH); m.recycle() }
        }
        val off = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        fun Canvas.one(x: Part?, m: Matrix, q: Paint = p) { if (x != null) on(m) { drawBitmap(x.bmp, x.x, x.y, q) } }
        val cloth = map { one(topBack, body); one(phonesBack, body); one(neck, body); one(top, body); one(phones, body); one(face, head, off); one(hair, head, off); one(lock, head, off) }
        return Made(out, tiny(out), cloth, map { one(face, head) }, box)
    }
    private fun tiny(b: Bitmap): IntArray {
        val m = Bitmap.createScaledBitmap(if (b.width > W / 2) Bitmap.createScaledBitmap(b, W / 2, H / 2, true) else b, MW, MH, true)
        return IntArray(MW * MH).also { m.getPixels(it, 0, MW, 0, 0, MW, MH) }
    }

    /** the friend's own picture in the same frame */
    private fun own(l: Look, half: Boolean): Bitmap? {
        val n = (if (l.girl) TrueFindArt.women else TrueFindArt.men)[l.face]
        val b = Friend.alone(Photos.app ?: return null, n) ?: return null
        val k = if (half) .5f else 1f
        val i = l.face * 2 + if (l.girl) 12 else 0; val u = W / 980f * k
        val tall = 940f * AT[i] * u; val wide = tall * b.width / b.height
        val x = (490f - AT[i] * AT[i + 1]) * u; val y = (FLOOR + ROOM) * k - tall
        return Bitmap.createBitmap((W * k).toInt(), (H * k).toInt(), Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(b, null, RectF(x, y, x + wide, y + tall), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
    }
    /** each friend's own picture against the frame: how much bigger, and where the face's middle is (in a picture 940 high) */
    private val AT = floatArrayOf(1.031f, 390.0f, 1.022f, 358.5f, 0.851f, 397.5f, 0.966f, 389.0f, 1.046f, 390.5f, 1.061f, 383.0f, 0.984f, 461.5f, 1.006f, 338.5f, 0.877f, 409.0f, 0.912f, 384.0f, 1.043f, 430.0f, 0.936f, 367.0f)

    /** the friends as their pieces make them, only the small maps (the last few) */
    private class Base(val small: IntArray, val cloth: IntArray, val face: IntArray, val box: BooleanArray, val own: IntArray)
    private val bases = object : LinkedHashMap<String, Base>(8, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Base>?) = size > 4 }

    /** the whole frame, nothing behind the person (worker thread): the friend's own picture, and the pieces only where something was changed */
    fun whole(l: Look, half: Boolean = false): Bitmap {
        val name = (if (l.girl) TrueFindArt.women else TrueFindArt.men)[l.face]
        val was = of(name)!!.copy(back = l.back)
        // (a friend who wears no earrings herself: they are laid over her picture, her ears stay her own)
        if (l.girl && was.wear == 0 && l.wear > 0 && l.hair == was.hair) {
            val out = whole(l.copy(wear = 0), half); val k = if (half) .5f else 1f; val w = l.face * 3 + 18
            part("ear_" + ('a' + l.wear), half)?.let { x ->
                Canvas(out).apply { translate(HEAD_AT[w + 1] * k, (HEAD_AT[w + 2] + ROOM) * k); scale(HEAD_AT[w], HEAD_AT[w]); drawBitmap(x.bmp, x.x, x.y, Paint(Paint.FILTER_BITMAP_FLAG)) }
            }
            return out
        }
        val pic = own(l, half) ?: return made(l, half).bmp
        if (l == was) return pic
        val now = made(l, half)
        // (other hair: its shade lies on all of the face and the clothes, so all of it is put together anew)
        if (l.hair != was.hair) { pic.recycle(); return now.bmp }
        val key = "$name|$half"
        val a = synchronized(bases) { bases[key] } ?: made(was, half).let { m -> Base(m.small, m.cloth, m.face, m.box, tiny(pic)).also { m.bmp.recycle(); synchronized(bases) { bases[key] = it } } }
        val n = MW * MH
        fun al(v: Int) = v ushr 24
        val diff = BooleanArray(n) { i -> val x = a.small[i]; val y = now.small[i]
            maxOf(Math.abs(al(x) - al(y)), if (maxOf(al(x), al(y)) < 8) 0 else maxOf(Math.abs(Color.red(x) - Color.red(y)), Math.abs(Color.green(x) - Color.green(y)), Math.abs(Color.blue(x) - Color.blue(y)))) > 8 }
        val m = spread(diff, 2)
        fun add(r: Int, test: (Int) -> Boolean) { val s = spread(BooleanArray(n, test), r); for (i in 0 until n) if (s[i]) m[i] = true }
        if (l.top != was.top || l.topTone != was.topTone || (!l.girl && l.wear != was.wear)) {
            val who = (l.face + if (l.girl) 6 else 0) * 3; val chin = ((540 * HEAD_AT[who] + HEAD_AT[who + 2] + ROOM) / 4).toInt() * MW
            add(5) { i -> al(a.cloth[i]) > 10 || al(now.cloth[i]) > 10 || (i >= chin && al(a.own[i]) > 1 && al(a.small[i]) < 242) }
        }
        if (l.girl && was.wear > 0 && l.wear != was.wear) add(6) { i -> diff[i] && i > MH / 2 * MW }   // (an earring's own shade goes with it)
        if (l.bindi != was.bindi || l.mous != was.mous || l.glass != was.glass) add(2) { i -> a.box[i] }
        if (was.glass > 0 && l.glass != was.glass) add(2) { i -> al(a.face[i]) > 12 }
        // (the two meet softly)
        val soft = blur(m)
        val mask = Bitmap.createBitmap(MW, MH, Bitmap.Config.ARGB_8888).apply { setPixels(IntArray(n) { (soft[it] * 255 + .5f).toInt().coerceIn(0, 255) shl 24 }, 0, MW, 0, 0, MW, MH) }
        val all = RectF(0f, 0f, pic.width.toFloat(), pic.height.toFloat())
        fun with(mode: PorterDuff.Mode) = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(mode) }
        Canvas(now.bmp).drawBitmap(mask, null, all, with(PorterDuff.Mode.DST_IN))
        Canvas(pic).apply { drawBitmap(mask, null, all, with(PorterDuff.Mode.DST_OUT)); drawBitmap(now.bmp, 0f, 0f, with(PorterDuff.Mode.ADD)) }
        now.bmp.recycle(); mask.recycle()
        return pic
    }
    /** [r] cells wider on every side */
    private fun spread(s: BooleanArray, r: Int): BooleanArray {
        val t = BooleanArray(s.size); val o = BooleanArray(s.size)
        for (y in 0 until MH) for (x in 0 until MW) if (s[y * MW + x]) for (i in maxOf(0, x - r)..minOf(MW - 1, x + r)) t[y * MW + i] = true
        for (y in 0 until MH) for (x in 0 until MW) if (t[y * MW + x]) for (i in maxOf(0, y - r)..minOf(MH - 1, y + r)) o[i * MW + x] = true
        return o
    }
    private fun blur(s: BooleanArray): FloatArray {
        val w = floatArrayOf(.0625f, .25f, .375f, .25f, .0625f)
        val t = FloatArray(s.size); val o = FloatArray(s.size)
        for (y in 0 until MH) for (x in 0 until MW) { var v = 0f; for (i in -2..2) if (s[y * MW + (x + i).coerceIn(0, MW - 1)]) v += w[i + 2]; t[y * MW + x] = v }
        for (y in 0 until MH) for (x in 0 until MW) { var v = 0f; for (i in -2..2) v += t[(y + i).coerceIn(0, MH - 1) * MW + x] * w[i + 2]; o[y * MW + x] = v }
        return o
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
