package app.truefind.android

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Random
import java.util.TimeZone

/** IsoTime.ms gives exactly what the old Tf.ms gave (the old one is copied here word for word), in several time zones */
class IsoTimeTest {
    /** Tf.ms before 3 Dec 2026, unchanged */
    private fun old(v: String?, plainUtc: Boolean = false): Long {
        val ZONED = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX")
        val PLAIN = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm")
        val s0 = v?.trim().orEmpty()
        if (s0.isEmpty()) return 0L
        val s = s0.replace(Regex("(\\.\\d{3})\\d+"), "$1").replace(Regex("\\.(\\d)(?!\\d)"), ".$100").replace(Regex("\\.(\\d\\d)(?!\\d)"), ".$10")
        fun tryParse(f: String, zone: TimeZone?): Long {
            return try {
                val p = SimpleDateFormat(f, Locale.US).apply { isLenient = false; if (zone != null) timeZone = zone }
                val pos = java.text.ParsePosition(0)
                val d = p.parse(s, pos)
                if (d != null && pos.index == s.length) d.time else 0L
            } catch (e: Exception) { 0L }
        }
        for (f in ZONED) { val t = tryParse(f, null); if (t > 0L) return t }
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(s)) return tryParse("yyyy-MM-dd", TimeZone.getTimeZone("UTC"))
        for (f in PLAIN) { val t = tryParse(f, if (plainUtc) TimeZone.getTimeZone("UTC") else null); if (t > 0L) return t }
        return 0L
    }

    private val was: TimeZone = TimeZone.getDefault()
    @After fun back() { TimeZone.setDefault(was) }

    private val fixed = listOf(
        "", " ", "null", "abc", "2026", "2026-12", "2026-12-03", " 2026-12-03 ", "2026-12-3", "2026-1-03", "2026-12-03 10:54:13",
        "2026-12-03T10:54", "2026-12-03T10:54Z", "2026-12-03T10:54:13", "2026-12-03T10:54:13Z", "2026-12-03T10:54:13z",
        "2026-12-03T10:54:13.1", "2026-12-03T10:54:13.12", "2026-12-03T10:54:13.123", "2026-12-03T10:54:13.1234", "2026-12-03T10:54:13.123456",
        "2026-12-03T10:54:13.5Z", "2026-12-03T10:54:13.52Z", "2026-12-03T10:54:13.123Z", "2026-12-03T10:54:13.123456Z", "2026-12-03T10:54:13.123456789Z",
        "2026-12-03T10:54:13+05:30", "2026-12-03T10:54:13.123+05:30", "2026-12-03T10:54:13.123456-08:00", "2026-12-03T10:54:13+0530",
        "2026-12-03T10:54:13+05", "2026-12-03T10:54:13+14:00", "2026-12-03T10:54:13-13:00", "2026-12-03T10:54:13+13:30", "2026-12-03T10:54:13+23:59",
        "2026-12-03T10:54:13+24:00", "2026-12-03T10:54:13+05:60", "2026-12-03T10:54:13.Z", "2026-12-03T10:54:13.", "2026-12-03T10:54:13,123",
        "2026-02-29", "2024-02-29", "2100-02-29", "2000-02-29", "1900-02-29", "2026-02-30T10:00:00", "2026-04-31T10:00:00Z", "2026-13-01",
        "2026-00-10", "2026-12-00", "2026-12-03T24:00:00", "2026-12-03T23:60:00", "2026-12-03T23:59:60", "2026-12-03T23:59:59.999Z",
        "1970-01-01", "1970-01-01T00:00:00Z", "1970-01-01T00:00:00.001Z", "1969-12-31T23:59:59Z", "1969-12-31", "1950-06-15", "1899-12-31",
        "1900-01-01", "1900-01-01T00:00:00", "2999-12-31T23:59:59Z", "3000-01-01", "0001-01-01", "2026-12-03T10:54:13Z ", "\t2026-12-03T10:54:13\n",
        "2026-03-08T02:30:00", "2026-03-29T02:30:00", "2026-10-25T01:30:00", "2026-11-01T01:30:00", "2026-10-04T02:15:00",
        "2026-12-03T10:54:13.000", "2026-12-03T10:54:13.0Z", "2026-12-03T00:00:00-00:00", "+2026-12-03", "2026-12-03T10:54:13Z123",
    )
    private val zones = listOf("UTC", "Asia/Kolkata", "America/New_York", "Europe/London", "Australia/Lord_Howe", "Pacific/Chatham", "America/Sao_Paulo")

    private fun check(v: String) {
        for (u in listOf(false, true)) assertEquals("\"$v\" plainUtc=$u in ${TimeZone.getDefault().id}", old(v, u), IsoTime.ms(v, u))
    }

    @Test fun sameAsBefore() {
        for (z in zones) {
            TimeZone.setDefault(TimeZone.getTimeZone(z))
            for (v in fixed) check(v)
        }
    }

    @Test fun sameAsBeforeRandom() {
        val r = Random(20261203L)
        fun two(n: Int) = (if (n < 10) "0" else "") + n
        for (z in zones) {
            TimeZone.setDefault(TimeZone.getTimeZone(z))
            repeat(4000) {
                val y = 1895 + r.nextInt(1110)
                val mo = r.nextInt(14); val d = r.nextInt(33); val h = r.nextInt(26); val mi = r.nextInt(62); val s = r.nextInt(62)
                val base = "$y-${two(mo)}-${two(d)}"
                val time = "T${two(h)}:${two(mi)}"
                val frac = when (r.nextInt(5)) { 0 -> ""; 1 -> ".${r.nextInt(10)}"; 2 -> ".${two(r.nextInt(100))}"; 3 -> ".${r.nextInt(1000).toString().padStart(3, '0')}"; else -> ".${r.nextInt(1_000_000).toString().padStart(6, '0')}" }
                val zone = when (r.nextInt(6)) { 0 -> ""; 1 -> "Z"; 2 -> "+${two(r.nextInt(15))}:${two(r.nextInt(61))}"; 3 -> "-${two(r.nextInt(14))}:${two(r.nextInt(60))}"; 4 -> "+05:30"; else -> "" }
                val v = when (r.nextInt(5)) { 0 -> base; 1 -> base + time; 2 -> "$base$time:${two(s)}$zone"; else -> "$base$time:${two(s)}$frac$zone" }
                check(v)
            }
        }
    }

    @Test fun formatsLikeANewFormatter() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        val inLocale = Locale("en", "IN")
        val t = 1_764_755_653_123L
        assertEquals(SimpleDateFormat("d MMM, h:mm a", inLocale).format(java.util.Date(t)), IsoTime.format("d MMM, h:mm a", inLocale, t))
        assertEquals(SimpleDateFormat("d MMM yyyy", inLocale).format(java.util.Date(t)), IsoTime.format("d MMM yyyy", inLocale, t))
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        assertEquals(SimpleDateFormat("d MMM, h:mm a", inLocale).format(java.util.Date(t)), IsoTime.format("d MMM, h:mm a", inLocale, t))
        val utc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        assertEquals(utc.format(java.util.Date(t)), IsoTime.isoUtc(t))
        assertEquals(t, IsoTime.ms(IsoTime.isoUtc(t)))
    }
}
