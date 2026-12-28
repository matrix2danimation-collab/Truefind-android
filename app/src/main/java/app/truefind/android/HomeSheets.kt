package app.truefind.android

import androidx.core.view.isGone

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** The pop-ups of Home: a person's sheet, all creators, dialogs, the matching screen. (A tap on Voice, Video or Random calls at
 *  once — no "Find someone?" question first: owner, 28 Dec 2026.) */
class HomeSheets(private val home: HomeScreen, private val pages: NativePages) {
    private val ctx: Context get() = home.context

    private var closePersonFn: (() -> Unit)? = null
    private var closeAllFn: (() -> Unit)? = null
    private var closeDialogFn: (() -> Unit)? = null
    private var personView: PersonCard? = null
    private var personP: JSONObject? = null
    private var stage: MatchStage? = null
    val matching: Boolean get() = stage != null

    fun closeAll() {
        closeDialogFn?.invoke(); closePersonFn?.invoke(); closeAllFn?.invoke()
        if (stage?.stageName == "search" || stage?.stageName == "random") home.cancelRandom()
        else if (stage?.stageName == "direct") home.cancelCall()
    }
    fun closePersonAndAll() { closePersonFn?.invoke(); closeAllFn?.invoke() }

    /** Back: the matching screen (search: cancel; a direct call being made: cancel; connecting: wait), else the layer closes its top pop-up */
    fun onBack(): Boolean {
        val s = stage ?: return false
        if (s.stageName == "search" || s.stageName == "random") home.cancelRandom()
        else if (s.stageName == "direct") home.cancelCall()
        return true
    }

    // ═════════════════ Weekly Top Creators: everyone ═════════════════
    /**
     * Weekly Top Creators → See all: a page of its own (owner, 19 Nov evening) — the first three on top (1 in the
     * middle, 2 and 3 on its sides), "Your rank", then 4 to 30 (TopCreatorsPage).
     */
    fun allCreators(): TopCreatorsPage {
        closeAllFn?.invoke()
        var close: () -> Unit = {}
        val page = TopCreatorsPage(ctx, home, this) { close() }
        close = pages.layer.page(page, z = 12f) { closeAllFn = null }
        closeAllFn = close
        return page
    }

    // ═════════════════ a person: Voice or Video with their price ([PersonCard]) ═════════════════
    fun person(p: JSONObject) {
        closePersonFn?.invoke()
        personP = p
        val c = PersonCard(ctx, HomeRules.fullName(p).ifEmpty { "Creator" }) { closePersonFn?.invoke() }
        personView = c
        refreshPerson()
        closePersonFn = pages.layer.sheet(c, One.SCRIM, 0.96f) { closePersonFn = null; personView = null; personP = null }
    }
    fun refreshPerson() {
        val p = personP ?: return
        personView?.fill(p, home.callingType, home.coins, { home.rateOf(it) }) { t -> home.callPerson(p, t) }
    }

    // ═════════════════ dialogs ═════════════════
    fun dialog(title: String, text: String, goLabel: String? = null, icon: View? = null, onGo: (() -> Unit)? = null) {
        closeDialogFn?.invoke()
        var close: () -> Unit = {}
        icon?.layoutParams = LinearLayout.LayoutParams(Ui.dpi(58f), Ui.dpi(58f))
        val card = One.dialogCard(ctx, title, text,
            if (goLabel != null) listOf(One.btn(ctx, "Not now", "second") { close() }, One.btn(ctx, goLabel) { close(); closeAll(); onGo?.invoke() })
            else listOf(One.btn(ctx, "OK") { close() }), icon)
        close = pages.layer.dialog(card) { closeDialogFn = null }
        closeDialogFn = close
    }

    fun safety(k: String) {
        val (svg, title, text) = when (k) {
            "verified" -> Triple(SAFE_V, "Verified Creators", "Every Creator is checked with a live video and approved by our team before she can earn. Real people only.")
            "payments" -> Triple(SAFE_L, "Secure Payments", "Coins are paid for through Google Play. We never see your card or UPI details.")
            else -> Triple(SAFE_P, "Block Anytime", "Your chats and calls stay private. Your number is never shared, and you can block anyone anytime.")
        }
        dialog(title, text, icon = SvgView(ctx, Svg.of(svg)))
    }

    /** Join card (the server says this member has not joined this app yet) — components/JoinAppCard.jsx */
    fun joinCard(app: String, onJoined: () -> Unit): View = JoinCard.build(ctx, app, onJoined)

    // ═════════════════ the full-screen "finding someone" while Random Match works ═════════════════
    /** [face]: the picture of the one who is being called (she stands on the stage); empty while it looks for someone: I do */
    fun showMatching(type: String, stageName: String, name: String, face: String = "", onCancel: () -> Unit) {
        val s = stage ?: MatchStage(ctx).also { st ->
            stage = st
            st.elevation = Ui.dp(95f)
            pages.rootView().addView(st, FrameLayout.LayoutParams(-1, -1))
        }
        // "direct": one person is being called from Home (Weekly Top Creators / a person's sheet) — it can be cancelled;
        // "random": Random Match is ringing one creator (it searches on after her) — it can be cancelled too
        val cancellable = stageName == "search" || stageName == "direct" || stageName == "random"
        s.show(if (stageName == "search") "search" else "calling", type, home.rateOf(type), if (face.isNotEmpty()) listOf(face) else home.myPhotoRaws(), name,
            if (stageName == "search") "Finding someone for you…" else null, if (cancellable) onCancel else null)
        s.stageName = stageName
    }
    fun hideMatching() {
        val s = stage ?: return
        stage = null
        s.animate().alpha(0f).setDuration(160).withEndAction { (s.parent as? FrameLayout)?.removeView(s) }.start()
    }

    companion object {
        const val CROWN = "<svg viewBox=\"0 0 24 19\"><path d=\"M2.4 6.4 7.2 10.2 12 3.4l4.8 6.8 4.8-3.8-1.7 9.1H4.1z\" fill=\"currentColor\"/><circle cx=\"2.4\" cy=\"5.6\" r=\"1.7\" fill=\"currentColor\"/><circle cx=\"12\" cy=\"2.4\" r=\"1.8\" fill=\"currentColor\"/><circle cx=\"21.6\" cy=\"5.6\" r=\"1.7\" fill=\"currentColor\"/><rect x=\"4\" y=\"16.6\" width=\"16\" height=\"2.2\" rx=\"1.1\" fill=\"currentColor\"/></svg>"
        const val SAFE_V = "<svg viewBox=\"0 0 24 24\"><defs><linearGradient id=\"v\" x1=\"0\" y1=\"0\" x2=\"0\" y2=\"1\"><stop offset=\"0\" stop-color=\"#48b4ff\"/><stop offset=\"1\" stop-color=\"#1572e8\"/></linearGradient></defs><path d=\"M3.85 8.62a4 4 0 0 1 4.78-4.77 4 4 0 0 1 6.74 0 4 4 0 0 1 4.78 4.78 4 4 0 0 1 0 6.74 4 4 0 0 1-4.77 4.78 4 4 0 0 1-6.75 0 4 4 0 0 1-4.78-4.77 4 4 0 0 1 0-6.76Z\" fill=\"url(#v)\"/><path d=\"m8.2 12.2 2.6 2.6 5-5.3\" fill=\"none\" stroke=\"#fff\" stroke-width=\"2.3\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/></svg>"
        const val SAFE_L = "<svg viewBox=\"0 0 24 24\"><defs><linearGradient id=\"l\" x1=\"0\" y1=\"0\" x2=\"0\" y2=\"1\"><stop offset=\"0\" stop-color=\"#4ade80\"/><stop offset=\"1\" stop-color=\"#16a34a\"/></linearGradient></defs><circle cx=\"12\" cy=\"12\" r=\"11.4\" fill=\"url(#l)\"/><rect x=\"7.4\" y=\"10.8\" width=\"9.2\" height=\"7\" rx=\"1.6\" fill=\"none\" stroke=\"#fff\" stroke-width=\"1.7\"/><path d=\"M9.3 10.8V9.1a2.7 2.7 0 0 1 5.4 0v1.7\" fill=\"none\" stroke=\"#fff\" stroke-width=\"1.7\"/><circle cx=\"12\" cy=\"14.2\" r=\"1.1\" fill=\"#fff\"/></svg>"
        const val SAFE_P = "<svg viewBox=\"0 0 24 24\"><defs><linearGradient id=\"p\" x1=\"0\" y1=\"0\" x2=\"0\" y2=\"1\"><stop offset=\"0\" stop-color=\"#ae9cff\"/><stop offset=\"1\" stop-color=\"#7a5cff\"/></linearGradient></defs><circle cx=\"12\" cy=\"12\" r=\"11.4\" fill=\"url(#p)\"/><path d=\"M12 5.6 7.2 7.5v3.6c0 3.1 2 5.5 4.8 6.4 2.8-.9 4.8-3.3 4.8-6.4V7.5z\" fill=\"none\" stroke=\"#fff\" stroke-width=\"1.6\" stroke-linejoin=\"round\"/><path d=\"m9.8 11.4 1.6 1.6 2.9-3\" fill=\"none\" stroke=\"#fff\" stroke-width=\"1.6\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/></svg>"
    }
}

/** A photo filling a box with round corners (the creators grid). */
class RectPhoto(ctx: Context, private val radius: Float) : View(ctx) {
    private var bmp: android.graphics.Bitmap? = null
    private var want: List<String> = emptyList()
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    private val r = android.graphics.RectF()
    fun set(raws: List<String>) {
        val list = raws.filter { it.isNotBlank() }.distinct()
        if (list == want && bmp != null) return
        want = list
        post {
            val w = max(width, Ui.dpi(80f)); val h = max(height, Ui.dpi(90f))
            bmp = Photos.cachedCover(list, w, h)
            invalidate()
            if (bmp == null && list.isNotEmpty()) Photos.loadCover(list, w, h) { b -> if (want == list && b != null) { bmp = b; invalidate() } }
        }
    }
    private val photoBrush = app.truefind.android.PhotoBrush()
    private val pGradient = app.truefind.android.GradientBrush(android.graphics.LinearGradient(0f, 0f, 1f, 0f, Ui.c("#e7e1ff"), Ui.c("#d7ceff"), android.graphics.Shader.TileMode.CLAMP))
    override fun onDraw(c: android.graphics.Canvas) {
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        val b = bmp
        if (b != null) {
            val k = max(width.toFloat() / b.width, height.toFloat() / b.height)
            p.shader = photoBrush.crop(b, k, (width - b.width * k) / 2f, (height - b.height * k) / 2f)
            c.drawRoundRect(r, radius, radius, p); p.shader = null
        } else {
            // the web's fallback: lavender gradient + the default avatar
            p.shader = pGradient.line(0f, 0f, 0f, height.toFloat())
            c.drawRoundRect(r, radius, radius, p); p.shader = null
            val s = min(width, height) * 0.62f
            c.withSavedCanvas { c.translate((width - s) / 2f, (height - s) / 2f); DefaultAvatar.draw(c, s); }
        }
    }
}

/** A row that wraps its children onto more lines (flex-wrap: wrap). */
class FlowRow(ctx: Context, private val gapX: Int, private val gapY: Int) : android.view.ViewGroup(ctx) {
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec).let { if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else it }
        var x = 0; var y = 0; var lineH = 0; var used = 0
        for (i in 0 until childCount) {
            val ch = getChildAt(i); if (ch.isGone) continue
            measureChild(ch, MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + ch.measuredWidth > maxW) { y += lineH + gapY; x = 0; lineH = 0 }
            x += ch.measuredWidth + gapX; lineH = max(lineH, ch.measuredHeight); used = max(used, x - gapX)
        }
        setMeasuredDimension(if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(wSpec) else min(used, maxW), y + lineH)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l
        layoutWrappedChildren(maxW, gapX, gapY, false, true, 0, 0)
    }
}

@Suppress("FunctionName") fun ViewGroupLp(w: Int, h: Int) = android.view.ViewGroup.LayoutParams(w, h)
@Suppress("unused") private val keepTV: Class<*> = TextView::class.java

/** Join card for one app membership ("truefind" or "secret") — components/JoinAppCard.jsx. */
object JoinCard {
    fun build(ctx: android.content.Context, app: String, onJoined: () -> Unit): View {
        val secret = app == "secret"
        val card = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            background = One.card(); setPadding(Ui.dpi(20f), Ui.dpi(22f), Ui.dpi(20f), Ui.dpi(20f))
        }
        card.addView(One.title(ctx, if (secret) "Reconnect" else "True Find", 20f).apply { gravity = Gravity.CENTER })
        card.addView(Tf.t(ctx, if (secret) "A separate private membership with its own map, requests, chat, premium and wallet. Joining does not touch your True Find account."
            else "Friendship discovery with its own likes, chats, calls and wallet. Joining does not touch your Reconnect account.", 14.5f, One.SUB, false).lineH(20f).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 8f))
        val err = Tf.t(ctx, "", 14f, One.RED, false).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        val btn = TfBtn(ctx, if (secret) "Join Reconnect" else "Join True Find", "primary", Tf.lu(Lu.Check, Color.WHITE, 16f, 2f))
        btn.setOnClickListener {
            if (btn.busy) return@setOnClickListener
            btn.busy = true; err.visibility = View.GONE
            Api.invoke("joinApp", JSONObject().put("app", app)) { r ->
                if (r.ok) { onJoined() } else { btn.busy = false; err.text = r.data.optString("error").ifEmpty { r.error ?: "Could not join." }; err.visibility = View.VISIBLE }
            }
        }
        card.addView(btn, Tf.ll(Tf.M, Tf.W, t = 20f))
        card.addView(err, Tf.ll(t = 12f))
        return card
    }
}
