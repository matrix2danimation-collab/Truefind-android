package app.truefind.android

import androidx.core.content.edit

import android.content.Context

/**
 * Demo profiles in Expert Talk (owner, 10 Dec 2026: "एक्सपर्ट टॉक के अंदर डेमो प्रोफाइल डालनी है, ताकि देख के हमें पता चले कि
 * कैसे क्या काम कर रहा है"). Only on the owner's own phones (an admin account, like the Showcase profiles on Home): Expert
 * Talk then runs on made-up experts and bookings (EtDemo) — the experts list, a profile, booking, My Sessions, the call
 * screen, the Become-an-Expert form, and the expert's own panel ("as an expert"). Nothing is sent to the server, no coins
 * move, no real expert is called. The DEMO pill on Expert Talk switches between member · expert · real.
 */
object EtShow {
    private const val PREF = "tf_et_demo"
    @Volatile private var off = false
    @Volatile private var expert = false
    private var loaded = false

    /** an admin's phone (the owner's), never the test pictures */
    val available: Boolean get() = Showcase.on && !Demo.on
    /** Expert Talk shows the demo now */
    val active: Boolean get() = available && !off
    val asExpert: Boolean get() = expert

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val sp = ctx.getSharedPreferences(PREF, 0)
        off = sp.getBoolean("off", false); expert = sp.getBoolean("expert", false)
    }

    fun set(ctx: Context, on: Boolean, asExpert: Boolean) {
        off = !on; expert = asExpert
        ctx.getSharedPreferences(PREF, 0).edit { putBoolean("off", off).putBoolean("expert", expert) }
    }

    const val SAY = "Demo — only you can see it. Nothing is saved, no coins move."
}
