package app.truefind.android

import android.app.Activity
import android.content.Context
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * Google Play's own "rate this app" card (Play In-App Review, launch 15 Dec 2026) — Play Store build only.
 * Asked after a real call of a minute or more is over and its rating sheet has closed: the first time after the
 * member's 3rd such call, then at most once in 60 days (Google also limits how often the card really shows).
 * Never tied to how the member rated the call, and nothing is asked before it (Google's rules for this card).
 */
object AppReview {
    private const val GAP_MS = 60L * 24 * 3600 * 1000

    fun activityOf(ctx: Context?): Activity? {
        var c = ctx
        while (c is android.content.ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }

    fun afterCall(act: Activity?, talkedSec: Long) {
        if (act == null || BuildConfig.SELF_UPDATE || Demo.on || talkedSec < 60) return
        val p = act.getSharedPreferences("tf_review", Context.MODE_PRIVATE)
        val calls = p.getInt("calls", 0) + 1
        p.edit().putInt("calls", calls).apply()
        val now = System.currentTimeMillis()
        if (calls < 3 || now - p.getLong("asked_at", 0L) < GAP_MS) return
        p.edit().putLong("asked_at", now).apply()
        try {
            val m = ReviewManagerFactory.create(act)
            m.requestReviewFlow().addOnCompleteListener { t ->
                if (t.isSuccessful && !act.isFinishing) try { m.launchReviewFlow(act, t.result) } catch (e: Throwable) { }
            }
        } catch (e: Throwable) { }
    }
}
