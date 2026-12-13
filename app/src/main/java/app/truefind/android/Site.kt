package app.truefind.android

import androidx.core.net.toUri

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * The website's public pages (Terms, Privacy, Refund, Guidelines, Child Safety) open in a browser tab over the app
 * (a Custom Tab: the app stays underneath and Back returns to it), never by leaving for the browser app
 * (1 Dec 2026, professional). Without a browser that can do tabs: the phone's browser, as before.
 */
object Site {
    fun open(ctx: Context, url: String): Boolean {
        try {
            val i = Intent(Intent.ACTION_VIEW, url.toUri())
            // a Custom Tab without the browser library: the session extra (empty) is what asks for it
            i.putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
            i.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", T36.BG)
            i.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
            ctx.startActivity(i)
            return true
        } catch (e: Exception) { }
        return try { ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())); true } catch (e: Exception) { false }
    }
}
