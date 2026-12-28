package app.truefind.android

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * TEST BUILDS ONLY — made-up Wallet data for the emulator pictures on GitHub
 * (MainActivity "tf_wallet" test mode). Never used in the real app.
 *
 * Scene words: "new" (first-recharge offer), "earn" (creator with earnings),
 * "pending" (a withdrawal in process), "girl" (Reconnect girl not verified
 * yet), "plan" (a Reconnect plan running), "admin", "empty" (no history),
 * "wallethang" (the Reconnect coin wallet never answers), "credhang" (the
 * credits never answer), "fail" (both answer 500) — the owner's endless loading, 21 Nov.
 * Owner, 7 Dec 2026 (Reconnect is paid with True Find coins; free coins work only on voice calls): "free" (20 of the
 * coins are free), "low" (only 20 bought coins + 40 free: a plan's button says "Add coins").
 */
class WalletDemo(private val scene: String) : WalletSource {
    private val main = Handler(Looper.getMainLooper())
    private val isNew = scene.contains("new")
    private val creator = scene.contains("earn")
    private val pending = scene.contains("pending")
    private val many = scene.contains("many")   // (test: a long history)
    private val girl = scene.contains("girl")
    private val plan = scene.contains("plan")
    private val admin = scene.contains("admin")
    private val empty = scene.contains("empty") || isNew
    /** test only: the member has already bought the ₹49 offer pack (each offer pack only once, 7 Dec 2026) */
    private val bought = scene.contains("bought")
    private val low = scene.contains("low")
    private var coins = if (low) 60L else if (isNew) 3153L else 1240L
    private var free = if (low) 40L else if (scene.contains("free")) 20L else 0L
    private var planOn = plan
    private var planUntil = if (plan) iso(-120.0) else ""
    private var planName = if (plan) "Weekly" else ""
    private var credits = if (plan) 5 else 0
    private val walletHang = scene.contains("wallethang")
    private val credHang = scene.contains("credhang")
    private val fail = scene.contains("fail")
    /** how many times each function was asked (the test log shows it: no needless asks) */
    private val asked = HashMap<String, Int>()

    private fun iso(hoursAgo: Double): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(java.util.Date(System.currentTimeMillis() - (hoursAgo * 3600_000).toLong()))

    private fun later(ms: Long = 450, f: () -> Unit) { main.postDelayed(f, ms) }

    private fun ok(d: JSONObject) = Api.Result(200, d, null)

    override fun fn(name: String, body: JSONObject, done: (Api.Result) -> Unit) {
        val app = body.optString("app", "truefind")
        val key = "$name:$app"
        asked[key] = (asked[key] ?: 0) + 1
        android.util.Log.i("TFWALLET", "asked $key x${asked[key]}")
        if (scene.contains("hangall")) return   // never answers (the loading outline)
        if (walletHang && name == "getWallet" && app == "secret") return   // never answers
        if (credHang && name == "getRequestCredits") return               // never answers
        if (fail && (name == "getRequestCredits" || (name == "getWallet" && app == "secret"))) {
            later { done(Api.Result(500, JSONObject().put("error", "Something went wrong. Please try again."), "Something went wrong. Please try again.")) }
            return
        }
        later {
            done(when (name) {
                "getWallet" -> ok(JSONObject()
                    .put("wallet", JSONObject().put("coins", if (app == "secret") 80 else coins).put("free_coins", if (app == "secret") 0 else free).put("earned_coins", if (creator) 8650 else 0))
                    .put("transactions", if (empty) JSONArray() else txs(app))
                    .put("first_offer", isNew)
                    .put("offers_bought", if (bought) JSONArray().put("n49") else JSONArray())
                    .put("offer_until", if (isNew) java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(System.currentTimeMillis() + 6L * 86_400_000L + 13L * 3_600_000L + 25L * 60_000L)) else "")
                    .put("my_profile_id", "demo-profile")
                    .put("account_type", if (creator) "creator" else "user")
                    .put("chat_rate_coins", if (creator) 5 else 0))
                "getRequestCredits" -> ok(JSONObject()
                    .put("credits", JSONObject().put("available_request_credits", credits).put("total_requests_sent", 7))
                    .put("plan", JSONObject().put("active", planOn).put("until", if (planOn) planUntil else "").put("name", if (planOn) planName else ""))
                    // the plans in coins and the coins to pay with (owner, 7 Dec 2026)
                    .put("plans", JSONArray(WData.PLANS.map { pl -> JSONObject().put("key", pl.key).put("name", pl.name).put("coins", pl.coins).put("credits", pl.credits).put("days_text", pl.days).apply { pl.tag?.let { put("tag", it) } } }))
                    .put("coins", JSONObject().put("total", coins).put("paid", coins - free).put("free", free))
                    .put("member", JSONObject().put("verified", !girl).put("free", girl && false).put("gender", if (girl) "female" else "male"))
                    .put("intro", JSONObject().put("available", !girl).put("verified", !girl).put("used", plan).put("had_plan", plan))
                    .put("purchases", if (plan) JSONArray()
                        .put(JSONObject().put("id", "p2").put("plan_name", "Weekly").put("status", "succeeded").put("amount_inr", 79).put("credits_purchased", 8).put("credits_added", 8).put("created_date", iso(20.0)))
                        .put(JSONObject().put("id", "p1").put("plan_name", "Daily").put("status", "succeeded").put("amount_inr", 19).put("credits_purchased", 3).put("credits_added", 3).put("created_date", iso(200.0)))
                        else JSONArray()))
                "topUpWallet" -> {
                    coins += 500
                    ok(JSONObject().put("wallet", JSONObject().put("coins", coins)).put("transaction_id", "tx_demo_77a1b2c3d4e5"))
                }
                "claimIntroOffer" -> if (coins - free < 5) Api.Result(402, JSONObject().put("error", "insufficient_coins").put("message", "Free coins can be used only for voice calls. Add coins to continue."), "insufficient_coins")
                    else { coins -= 5; credits += 1; ok(JSONObject().put("ok", true).put("credits", 1).put("wallet", JSONObject().put("coins", coins).put("free_coins", free))) }
                "buyReconnectPlan" -> {
                    val pl = WData.PLANS.firstOrNull { it.key == body.optString("plan") }
                    if (pl == null) Api.Result(400, JSONObject().put("error", "unknown_plan"), "unknown_plan")
                    else if (coins - free < pl.coins) Api.Result(402, JSONObject().put("error", "insufficient_coins").put("need", pl.coins).put("coins", coins).put("paid_coins", coins - free).put("free_coins", free)
                        .put("message", if (coins >= pl.coins && free > 0) "Free coins can be used only for voice calls. Add coins to take the ${pl.name} plan (${pl.coins} coins)." else "You need ${pl.coins} coins for the ${pl.name} plan. Add coins in your Wallet."), "insufficient_coins")
                    else {
                        coins -= pl.coins; credits += pl.credits; planOn = true
                        planUntil = iso(-24.0 * if (pl.key == "day") 1 else if (pl.key == "week") 7 else 30); planName = pl.name
                        ok(JSONObject().put("ok", true).put("plan", pl.key).put("name", pl.name).put("coins", pl.coins).put("credits_added", pl.credits).put("credits", credits)
                            .put("until", planUntil)
                            .put("wallet", JSONObject().put("coins", coins).put("free_coins", free).put("paid_coins", coins - free)))
                    }
                }
                "createPremiumCheckout" -> Api.Result(503, JSONObject().put("error", "Payments are not configured yet."), "Payments are not configured yet.")
                "updateMyProfile" -> ok(JSONObject().put("ok", true).put("payout_request_amount", body.optJSONObject("withdraw")?.optInt("amount") ?: 0).put("payout_requested_at", iso(0.0)))
                else -> Api.Result(404, JSONObject().put("error", "Not found"), "Not found")
            })
        }
    }

    override fun me(done: (user: JSONObject?, profile: JSONObject?, ok: Boolean) -> Unit) {
        later(300) {
            val user = JSONObject().put("id", "demo-user").put("role", if (admin) "admin" else "user")
            val at = iso(300.0)
            val prof = JSONObject().put("id", "demo-profile").put("gender", if (creator) "female" else "male")
            if (creator) {
                prof.put("creator_submitted_at", at).put("creator_reviewed_for", at).put("creator_status", "approved")
                    .put("creator_approved_upi_id", "riya.sharma@okaxis")
                    .put("payout_paid_total", 2000).put("payout_fy", WData.currentFY()).put("payout_fy_share_paid", 1340)
                if (pending) prof.put("payout_request_amount", 1500).put("payout_requested_at", iso(5.0))
            }
            done(user, prof, true)
        }
    }

    private fun txs(app: String): JSONArray {
        val a = JSONArray()
        val rows = if (app == "secret") listOf(
            Triple("Gift sent · Chocolates", -2, 3.0), Triple("Coins added", 100, 30.0), Triple("Gift sent · Good night", -1, 50.0),
        ) else listOf(
            Triple("Video call with Simran", -90, 1.5), Triple("Voice call with Riya", -40, 6.0), Triple("Daily free coins", 10, 20.0),
            Triple("Gift sent · Rose", -10, 26.0), Triple("DEMO top-up (no real money): 500 coins · ₹259 pack", 500, 48.0),
            Triple("Heart Chase Boxes entry", -15, 52.0), Triple("Voice call with Anjali", -30, 75.0), Triple("Daily free coins", 10, 96.0),
        )
        rows.forEachIndexed { i, (d, amt, h) ->
            a.put(JSONObject().put("id", "wtx_demo_${1000 + i}abcdef").put("description", d).put("amount", amt).put("created_date", iso(h))
                .put("type", if (amt >= 0) "topup" else "spend"))
        }
        // (test: a long history, as on the owner's own account)
        if (many && app != "secret") repeat(110) { i -> a.put(JSONObject().put("id", "wtx_many_$i").put("description", if (i % 3 == 0) "Voice call with Riya" else "Gift sent · Rose")
            .put("amount", if (i % 5 == 0) 60 else -15).put("created_date", iso(100.0 + i * 9)).put("type", "spend")) }
        return a
    }
}
