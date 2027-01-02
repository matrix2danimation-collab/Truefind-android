package app.truefind.android

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.text.InputFilter
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.widget.EditText
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * Admin panel sign-ins approved on the admin's phone with the FINGERPRINT ONLY (owner, 14 Dec 2026: "pattern nahi,
 * password nahi, sirf finger"). The app keeps a key in the phone's secure chip (Android Keystore) that only a strong
 * biometric can unlock — no pattern, PIN or password can — and the server (functions/adminApprove) trusts nothing but
 * that key's signature. Each admin links his own phone once (the 6-digit code the panel shows); then every panel
 * sign-in sends a notification here (/admin-approve?id=…): Approve → fingerprint → the panel opens.
 */
object AdminApprove {
    private const val ALIAS = "tf_admin_fingerprint"
    private const val KS = "AndroidKeyStore"

    private fun ks() = KeyStore.getInstance(KS).apply { load(null) }
    private fun publicKey(): String = try {
        ks().getCertificate(ALIAS)?.publicKey?.encoded?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty()
    } catch (e: Exception) { "" }

    /** the key a fingerprint (strong biometric) must unlock for every single use */
    @androidx.annotation.RequiresApi(28)
    private fun makeKey(): String {
        if (publicKey().isNotEmpty()) return publicKey()
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            // a finger added to the phone later (that needs only the pattern / PIN) kills this key: only the fingers
            // there when the phone was linked can approve (owner's security check, 14 Dec 2026); then link it again
            .setInvalidatedByBiometricEnrollment(true)
        // biometric only, every use (Android 11+ says it outright; on 9–10 a per-use key can only be unlocked by a biometric)
        if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KS).apply { initialize(spec.build()) }.generateKeyPair()
        return publicKey()
    }

    private fun toast(act: Activity, s: String) = OneToast.show(act, s, ms = 4000)

    /** a notification (or a link) of the panel: [path] = /admin-approve?id=…  or  /admin-approve?link=1 */
    fun open(act: Activity, path: String) {
        if (Build.VERSION.SDK_INT < 28) { toast(act, "The fingerprint approval needs Android 9 or newer."); return }
        val q = try { android.net.Uri.parse("x://x$path") } catch (e: Exception) { null }
        val id = q?.getQueryParameter("id").orEmpty()
        val link = q?.getQueryParameter("link") == "1"
        // signed out by that very panel sign-in: the sign-in page offers the fingerprint, then the ask opens by itself
        // (a phone not linked yet: he signs in with his number, then the page he tapped opens by itself)
        if (Api.token.isEmpty()) { keep(path); if (!canReturn(act)) toast(act, "Sign in to the app first."); return }
        load(act, id, link)
    }

    @androidx.annotation.RequiresApi(28)
    private fun load(act: Activity, id: String, link: Boolean) {
        Api.invoke("adminApprove", JSONObject().put("action", "pending").put("public_key", publicKey())) { r ->
            if (act.isFinishing) return@invoke
            if (r.status == 401) { keep("/admin-approve?" + if (link) "link=1" else "id=$id"); Auth.onEnded?.invoke(); return@invoke }
            if (!r.ok) { toast(act, r.data.optString("error").ifEmpty { "Could not reach the server. Try again." }); return@invoke }
            val linked = r.data.optBoolean("linked")
            setLinked(act, linked)
            if (!linked || link) {
                if (linked) { toast(act, "This phone is already linked."); return@invoke }
                askCode(act, id)
                return@invoke
            }
            val list = r.data.optJSONArray("pending")
            var ask: JSONObject? = null
            for (i in 0 until (list?.length() ?: 0)) { val a = list!!.optJSONObject(i); if (a != null && (id.isEmpty() || a.optString("id") == id)) { ask = a; break } }
            if (ask == null) { toast(act, if (id.isEmpty()) "Nothing to approve right now." else "This sign-in is already answered or too old."); return@invoke }
            confirm(act, ask)
        }
    }

    @androidx.annotation.RequiresApi(28)
    private fun askCode(act: Activity, id: String) {
        val box = EditText(act).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(6))
            hint = "6-digit code"
            gravity = Gravity.CENTER
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(22f)); setTextColor(One.INK); setHintTextColor(One.HINT); typeface = Ui.bold
            background = One.field(); setPadding(Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f))
        }
        OneDialog(act, "Link this phone", "On the admin panel: Security → Link phone. Type the 6-digit code shown there, then touch the fingerprint sensor.", box) { close -> listOf(
            One.btn(act, "Cancel", "second") { close() },
            One.btn(act, "Link phone") link@{
                val code = box.text.toString().filter { it.isDigit() }
                if (code.length != 6) { box.background = One.field(bad = true); return@link }
                close()
                val pub = try { makeKey() } catch (e: Exception) {
                    toast(act, "Add a fingerprint in your phone's Settings first."); return@link
                }
                sign(act, "Link this phone", "Admin panel · fingerprint only", "tf-admin-link:$code") { sig ->
                    val body = JSONObject().put("action", "link").put("code", code).put("public_key", pub).put("signature", sig)
                        .put("device", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim())
                    Api.invoke("adminApprove", body) { r ->
                        if (act.isFinishing) return@invoke
                        if (!r.ok) { toast(act, r.data.optString("error").ifEmpty { "Could not link. Try again." }); return@invoke }
                        setLinked(act, true)
                        toast(act, "Phone linked. Panel sign-ins will ask for your fingerprint here.")
                        if (id.isNotEmpty()) load(act, id, false)
                    }
                }
            })
        }.show()
    }

    @androidx.annotation.RequiresApi(28)
    private fun confirm(act: Activity, ask: JSONObject) {
        val id = ask.optString("id")
        val time = try {
            val t = java.time.Instant.parse(ask.optString("created_date").replace(" ", "T").let { if (it.endsWith("Z") || it.contains("+")) it else it + "Z" })
            java.time.format.DateTimeFormatter.ofPattern("h:mm a").withZone(java.time.ZoneId.systemDefault()).format(t)
        } catch (e: Exception) { "" }
        OneDialog(act, "Admin panel sign-in", "${ask.optString("device")}${if (time.isNotEmpty()) " · $time" else ""}\n\nIs this you?") { close -> listOf(
            One.btn(act, "Not me", "second") {
                close()
                Api.invoke("adminApprove", JSONObject().put("action", "decide").put("id", id).put("approve", false)) { r ->
                    if (!act.isFinishing) toast(act, if (r.ok) "Blocked. That sign-in can't open the panel." else r.data.optString("error").ifEmpty { "Try again." })
                }
            },
            One.btn(act, "Yes, it's me") { close(); pickNumber(act, ask) })
        }.show()
    }

    /** the number to match: the panel shows one, the phone offers three (a stranger's sign-in can't be approved by a
     *  tap by mistake); a wrong pick blocks that sign-in on the server */
    @androidx.annotation.RequiresApi(28)
    private fun pickNumber(act: Activity, ask: JSONObject) {
        val id = ask.optString("id")
        val arr = ask.optJSONArray("choices")
        val nums = (0 until (arr?.length() ?: 0)).map { arr!!.optInt(it) }.filter { it in 10..99 }
        if (nums.size != 3) { toast(act, "Update the True Find app, then try again."); return }
        val row = android.widget.LinearLayout(act)
        lateinit var box: OneDialog
        nums.forEachIndexed { i, pick ->
            row.addView(One.btn(act, "$pick", "soft", size = 22f) {
                box.close()
                sign(act, "Approve admin sign-in", "Number $pick · ${ask.optString("device")}", "tf-admin-approve:$id:${ask.optString("challenge")}:$pick") { sig ->
                    val body = JSONObject().put("action", "decide").put("id", id).put("approve", true).put("pick", pick)
                        .put("public_key", publicKey()).put("signature", sig)
                    Api.invoke("adminApprove", body) { r ->
                        if (act.isFinishing) return@invoke
                        toast(act, if (r.ok) "Approved. The panel opens now." else r.data.optString("error").ifEmpty { "Could not approve. Try again." })
                    }
                }
            }, android.widget.LinearLayout.LayoutParams(0, Ui.dpi(56f), 1f).apply { if (i > 0) leftMargin = Ui.dpi(10f) })
        }
        box = OneDialog(act, "Tap the number shown on the admin panel", body = row) { close -> listOf(One.btn(act, "Cancel", "second") { close() }) }.show()
    }

    // ── back into the app with the fingerprint (owner, 2 Jan 2027) ──
    // The 2-step code of a panel sign-in ends the same person's other sign-ins on the server (Supabase Auth's own rule),
    // so the admin's app was signed out each time. On a linked phone the sign-in page then offers the fingerprint: the
    // server gives a new, ordinary app sign-in for the key's signature, no WhatsApp code. Only after a sign-in the
    // server ended, never after his own Log out.
    private const val PREFS = "tf_admin_phone"
    private fun prefs(ctx: android.content.Context) = ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    private fun setLinked(ctx: android.content.Context, on: Boolean) = prefs(ctx).edit().putBoolean("linked", on).apply()
    /** the server ended the sign-in on this phone ([on]), or somebody signed in / logged out himself (not [on]) */
    fun ended(ctx: android.content.Context, on: Boolean) {
        val p = prefs(ctx)
        if (on && !p.getBoolean("linked", false)) return
        if (p.getBoolean("ended", false) != on) p.edit().putBoolean("ended", on).apply()
    }
    fun canReturn(ctx: android.content.Context): Boolean = Build.VERSION.SDK_INT >= 28 && !Demo.on &&
        prefs(ctx).getBoolean("linked", false) && prefs(ctx).getBoolean("ended", false) && publicKey().isNotEmpty()

    private var kept = ""
    private var keptAt = 0L
    private fun keep(path: String) { kept = path; keptAt = android.os.SystemClock.elapsedRealtime() }
    /** signed in again: what he had tapped while signed out opens now (10 minutes at most) */
    fun resume(act: Activity) {
        val p = kept
        kept = ""
        if (p.isNotEmpty() && android.os.SystemClock.elapsedRealtime() - keptAt < 10 * 60_000L) main.postDelayed({ if (!act.isFinishing && Api.token.isNotEmpty()) open(act, p) }, 900)
    }

    private var asking: OneDialog? = null
    /** over the sign-in page: "Use fingerprint"; [done] once signed in again */
    fun offerReturn(act: Activity, done: () -> Unit) {
        if (!canReturn(act) || act.isFinishing || asking != null) return
        returnBox(act, { asking = null }) { if (Build.VERSION.SDK_INT >= 28) comeBack(act, done) }
    }
    /** (also the test picture) */
    internal fun returnBox(act: Activity, closed: () -> Unit, go: () -> Unit) {
        asking = OneDialog(act, "Welcome back", "You signed in to the admin panel, so the app signed out for safety. Touch the fingerprint sensor to come back. No code needed.", onClosed = closed) { close -> listOf(
            One.btn(act, "Use my number", "second") { close() }, One.btn(act, "Use fingerprint") { close(); go() })
        }.show()
    }
    private val io by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    @androidx.annotation.RequiresApi(28)
    private fun comeBack(act: Activity, done: () -> Unit) {
        fun failed(r: Api.Result) {
            if (r.data.optString("code") == "phone_unlinked") setLinked(act, false)
            toast(act, r.error ?: "Could not sign you in. Please use your number.")
            // (a second try stays one tap away; an unlinked phone goes on with the number)
            offerReturn(act, done)
        }
        io.execute {
            val r = Supa.openFunction("adminApprove", JSONObject().put("action", "return_request").put("public_key", publicKey()))
            main.post {
                if (act.isFinishing || act.isDestroyed || Api.token.isNotEmpty()) return@post
                if (!r.ok) { failed(r); return@post }
                val id = r.data.optString("id")
                sign(act, "Back to True Find", "Fingerprint only", "tf-admin-return:$id:${r.data.optString("challenge")}", { offerReturn(act, done) }) { sig ->
                    io.execute {
                        val r2 = Supa.openFunction("adminApprove", JSONObject().put("action", "return").put("id", id).put("signature", sig))
                        main.post after@{
                            // (signed in with the number meanwhile: that one stays)
                            if (act.isFinishing || act.isDestroyed || Api.token.isNotEmpty()) return@after
                            if (!r2.ok || !Auth.take(act, r2.data)) { failed(r2); return@after }
                            ended(act, false)
                            kept = ""   // (the waiting sign-in is asked for below)
                            done()
                            waiting(act)
                        }
                    }
                }
            }
        }
    }

    /** back in the app: the panel sign-in that waits for this phone opens by itself (its notification may be gone) */
    @androidx.annotation.RequiresApi(28)
    private fun waiting(act: Activity) {
        Api.invoke("adminApprove", JSONObject().put("action", "pending").put("public_key", publicKey())) { r ->
            val ask = r.data.optJSONArray("pending")?.optJSONObject(0)
            if (r.ok && ask != null && r.data.optBoolean("linked") && !act.isFinishing) confirm(act, ask)
        }
    }

    private var offered = false
    /**
     * The app's own admin powers (demo coins, any creator's earnings, demo modes …) are locked until this phone's
     * fingerprint unlocks this sign-in, for 12 hours (owner, 14 Dec 2026). getAppConfig says "admin_locked": offered
     * once per app start; [done] after unlocking (the app asks its settings again).
     */
    fun offerUnlock(act: Activity, done: () -> Unit) {
        if (offered || Build.VERSION.SDK_INT < 28 || act.isFinishing) return
        val pub = publicKey()
        if (pub.isEmpty()) return // this phone isn't linked: nothing to unlock with (link it from the panel)
        offered = true
        OneDialog(act, "Admin mode is locked", "Unlock the admin tools in this app with your fingerprint (for 12 hours).") { close -> listOf(
            One.btn(act, "Later", "second") { close() }, One.btn(act, "Unlock") { close(); unlock(act, pub, done) })
        }.show()
    }

    @androidx.annotation.RequiresApi(28)
    private fun unlock(act: Activity, pub: String, done: () -> Unit) {
        Api.invoke("adminApprove", JSONObject().put("action", "app_unlock_request").put("public_key", pub)) { r ->
            if (act.isFinishing) return@invoke
            if (!r.ok) { toast(act, r.data.optString("error").ifEmpty { "Could not unlock. Try again." }); return@invoke }
            val challenge = r.data.optString("challenge")
            sign(act, "Unlock admin mode", "True Find · fingerprint only", "tf-admin-unlock:$challenge") { sig ->
                Api.invoke("adminApprove", JSONObject().put("action", "app_unlock").put("public_key", pub).put("signature", sig)) { r2 ->
                    if (act.isFinishing) return@invoke
                    if (r2.ok) { toast(act, "Admin mode unlocked for 12 hours."); done() }
                    else toast(act, r2.data.optString("error").ifEmpty { "Could not unlock. Try again." })
                }
            }
        }
    }

    /** signs [text] with the key — only after a fingerprint (no pattern / PIN / password button) */
    @androidx.annotation.RequiresApi(28)
    private fun sign(act: Activity, title: String, sub: String, text: String, stopped: () -> Unit = {}, done: (String) -> Unit) {
        val sig = try {
            Signature.getInstance("SHA256withECDSA").apply { initSign(ks().getKey(ALIAS, null) as PrivateKey) }
        } catch (e: KeyPermanentlyInvalidatedException) {
            try { ks().deleteEntry(ALIAS) } catch (x: Exception) { /* gone already */ }
            toast(act, "The phone's fingerprint key was reset. Link the phone again (panel → Security → Link phone)."); return
        } catch (e: Exception) { toast(act, "This phone's fingerprint key is missing. Link the phone again."); return }
        val b = BiometricPrompt.Builder(act).setTitle(title).setSubtitle(sub)
            .setNegativeButton("Cancel", act.mainExecutor) { _, _ -> stopped() }
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        b.build().authenticate(BiometricPrompt.CryptoObject(sig), CancellationSignal(), act.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val s = result.cryptoObject?.signature ?: return
                        s.update(text.toByteArray(Charsets.UTF_8))
                        done(Base64.encodeToString(s.sign(), Base64.NO_WRAP))
                    } catch (e: Exception) { toast(act, "Could not sign. Try again.") }
                }
                override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                    if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED)
                        toast(act, msg?.toString() ?: "Fingerprint not available.")
                    stopped()
                }
            })
    }
}
