package app.truefind.android

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/**
 * A date text → milliseconds, fast (owner, 3 Dec 2026: "never a hang" — page speed report of build 0.1.534).
 *
 * Every server answer held the owner's phone 60–280 ms while it was put on the page, and most of that was this one
 * step: each date was read by making up to five new SimpleDateFormats and four new Regexes, and Home sorts its people
 * by date on every answer — hundreds of dates each time. The shapes the server writes (2026-12-03,
 * 2026-12-03T10:54:13, …13.123456, …Z, …+05:30) are now read by hand, with exactly the same result as before
 * (IsoTimeTest checks them against the old way, in several time zones); any other shape still goes the old way.
 *
 * The rules (the web's new Date(v)): a date alone is UTC midnight; a date and time with no zone is the phone's own
 * time ([plainUtc]: UTC instead); "Z" / "+05:30" as written; 0 = not a date (a time before 1970 too, except a date
 * alone, which is kept as it is).
 */
object IsoTime {
    private val FRAC3 = Regex("(\\.\\d{3})\\d+")
    private val FRAC1 = Regex("\\.(\\d)(?!\\d)")
    private val FRAC2 = Regex("\\.(\\d\\d)(?!\\d)")
    private val BARE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val ZONED = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX")
    private val PLAIN = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm")
    /** quick() doesn't know the shape: the old way reads it */
    private const val SLOW = Long.MIN_VALUE

    fun ms(v: String?, plainUtc: Boolean = false): Long {
        val s0 = v?.trim().orEmpty()
        if (s0.isEmpty()) return 0L
        val q = quick(s0, plainUtc)
        return if (q != SLOW) q else slow(s0, plainUtc)
    }

    /** the old way, unchanged (its Regexes are made once now; they give the same results) */
    internal fun slow(s0: String, plainUtc: Boolean): Long {
        val s = s0.replace(FRAC3, "$1").replace(FRAC1, ".$100").replace(FRAC2, ".$10")
        fun tryParse(f: String, zone: TimeZone?): Long {
            return try {
                val p = SimpleDateFormat(f, Locale.US).apply { isLenient = false; if (zone != null) timeZone = zone }
                val pos = ParsePosition(0)
                val d = p.parse(s, pos)
                if (d != null && pos.index == s.length) d.time else 0L
            } catch (e: Exception) { 0L }
        }
        for (f in ZONED) { val t = tryParse(f, null); if (t > 0L) return t }
        if (BARE.matches(s)) return tryParse("yyyy-MM-dd", TimeZone.getTimeZone("UTC"))
        for (f in PLAIN) { val t = tryParse(f, if (plainUtc) TimeZone.getTimeZone("UTC") else null); if (t > 0L) return t }
        return 0L
    }

    /** two digits at [i] (-1 when they aren't) */
    private fun d2(s: String, i: Int): Int {
        if (i + 1 >= s.length) return -1
        val a = s[i] - '0'; val b = s[i + 1] - '0'
        return if (a in 0..9 && b in 0..9) a * 10 + b else -1
    }

    /**
     * The usual shapes by hand: YYYY-MM-DD, then optionally THH:mm, :ss, .fraction (any number of digits; the first
     * three are the milliseconds, as the old way cut them), and after the seconds Z or ±hh:mm. Years 1900–2999 only
     * (the old way's calendar is the same plain one there). A date that does not exist (30 Feb, 24:00) is 0, as before.
     */
    private fun quick(s: String, plainUtc: Boolean): Long {
        val n = s.length
        if (n < 10 || s[4] != '-' || s[7] != '-') return SLOW
        val y1 = d2(s, 0); val y2 = d2(s, 2); val mo = d2(s, 5); val d = d2(s, 8)
        if (y1 < 0 || y2 < 0 || mo < 0 || d < 0) return SLOW
        val y = y1 * 100 + y2
        if (y < 1900 || y > 2999) return SLOW
        if (n == 10) return if (validDay(y, mo, d)) utc(y, mo, d, 0, 0, 0, 0) else 0L
        if (n < 16 || s[10] != 'T' || s[13] != ':') return SLOW
        val h = d2(s, 11); val mi = d2(s, 14)
        if (h < 0 || mi < 0) return SLOW
        var i = 16
        var sec = 0; var msx = 0
        var hasSec = false; var hasMs = false
        if (i < n && s[i] == ':') {
            sec = d2(s, i + 1)
            if (sec < 0) return SLOW
            hasSec = true; i += 3
            if (i < n && s[i] == '.') {
                var j = i + 1
                while (j < n && s[j] in '0'..'9') j++
                val digits = j - i - 1
                if (digits == 0) return SLOW
                var v = 0
                for (k in 0 until 3) v = v * 10 + (if (k < digits) s[i + 1 + k] - '0' else 0)
                msx = v; hasMs = true; i = j
            }
        }
        var off = 0
        var zoned = false
        if (i < n) {
            if (!hasSec) return SLOW
            val c = s[i]
            if (c == 'Z' && i + 1 == n) zoned = true
            else if ((c == '+' || c == '-') && i + 6 == n && s[i + 3] == ':') {
                val oh = d2(s, i + 1); val om = d2(s, i + 4)
                if (oh < 0 || om < 0 || oh > 12 || om > 59) return SLOW
                off = (oh * 60 + om) * 60_000 * (if (c == '-') -1 else 1)
                zoned = true
            } else return SLOW
        }
        if (!validDay(y, mo, d) || h > 23 || mi > 59 || sec > 59) return 0L
        val t = when {
            zoned -> utc(y, mo, d, h, mi, sec, msx) - off
            plainUtc -> utc(y, mo, d, h, mi, sec, msx)
            else -> local(y, mo, d, h, mi, sec, msx, hasSec, hasMs)
        }
        return if (t > 0L) t else 0L
    }

    private fun validDay(y: Int, m: Int, d: Int): Boolean {
        if (m < 1 || m > 12 || d < 1) return false
        val dim = when (m) { 2 -> if ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
        return d <= dim
    }

    /** days since 1 Jan 1970 of a calendar date */
    private fun days(y0: Int, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }

    private fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int, ms: Int): Long =
        ((days(y, mo, d) * 24L + h) * 60L + mi) * 60_000L + s * 1000L + ms

    /** the phone's own time: the same calendar the old way used (its summer-time gaps and all), kept per thread */
    private class LocalCal { var zone = ""; val cal = GregorianCalendar(Locale.US) }
    private val localCal = ThreadLocal<LocalCal>()
    private fun local(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int, ms: Int, hasSec: Boolean, hasMs: Boolean): Long {
        val tz = TimeZone.getDefault()
        val lc = localCal.get() ?: LocalCal().also { localCal.set(it) }
        val c = lc.cal
        if (lc.zone != tz.id) { c.timeZone = tz; lc.zone = tz.id }
        c.clear()
        c.isLenient = false
        c.set(Calendar.YEAR, y); c.set(Calendar.MONTH, mo - 1); c.set(Calendar.DAY_OF_MONTH, d)
        c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, mi)
        if (hasSec) c.set(Calendar.SECOND, s)
        if (hasMs) c.set(Calendar.MILLISECOND, ms)
        return try { c.timeInMillis } catch (e: IllegalArgumentException) { 0L }
    }

    // ── showing dates: one formatter per pattern and thread (a new SimpleDateFormat is slow to make) ──
    private val fmts = ThreadLocal<HashMap<String, SimpleDateFormat>>()
    /** [t] as [pattern] in [locale], in [zone] (null = the phone's own) — the same text a new SimpleDateFormat gives */
    fun format(pattern: String, locale: Locale, t: Long, zone: TimeZone? = null): String {
        val map = fmts.get() ?: HashMap<String, SimpleDateFormat>().also { fmts.set(it) }
        val key = pattern + "|" + locale.toString()
        val f = map.getOrPut(key) { SimpleDateFormat(pattern, locale) }
        f.timeZone = zone ?: TimeZone.getDefault()
        return f.format(java.util.Date(t))
    }
    /**
     * The day [t] falls on, as a plain number (the phone's own time zone, its offset on that day): two times are on the
     * same day when their numbers match, "yesterday" is one less — the same days a Calendar gives, without making one
     * (8 Dec 2026: lists made two calendars a row at each draw)
     */
    fun dayNo(t: Long, zone: TimeZone = TimeZone.getDefault()): Long = Math.floorDiv(t + zone.getOffset(t), 86_400_000L)
    private val UTC_ZONE: TimeZone = TimeZone.getTimeZone("UTC")
    /** [t] as the server writes it: 2026-12-03T10:54:13.123Z */
    fun isoUtc(t: Long): String = format("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US, t, UTC_ZONE)
}
