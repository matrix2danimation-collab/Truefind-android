package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * A person's card, from a tap on a face (owner, 28 Dec 2026, his pick 6 A of four): the open face comes out of the top of a
 * white pop-up, as on the first page and Explore; under it name, Online and city, her talk time of this week, and the two
 * calls with their price (Voice purple, Video black). The part over the pop-up is see-through: a tap there closes it.
 */
@SuppressLint("ViewConstructor")
internal class PersonCard(ctx: Context, label: String, onClose: () -> Unit) : FrameLayout(ctx) {
    private val wide = resources.displayMetrics.widthPixels / Ui.density
    private val size = minOf(FACE, wide * .60f)
    private val face = OpenFace(ctx, size)
    private val col = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)

    init {
        contentDescription = label
        clipChildren = false
        setOnClickListener { onClose() }
        val over = ROOM + size * .53f          // the pop-up's top edge, from the top of this view
        val low = ROOM + size - over           // how far the face comes down into it
        col.apply {
            background = Tf.topRound(Color.WHITE, 28f)
            isClickable = true
            setPadding(Ui.dpi(One.SIDE), Ui.dpi(low + 6f), Ui.dpi(One.SIDE), Ui.dpi(22f))
        }
        addView(col, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(over) })
        fun quiet(v: View, w: Int, h: Int, side: Int, x: Float, y: Float) = addView(v, LayoutParams(w, h, Gravity.TOP or side).apply {
            topMargin = Ui.dpi(over + y); if (side == Gravity.START) leftMargin = Ui.dpi(x) else rightMargin = Ui.dpi(x)
        })
        quiet(DotLine(ctx, "M8 60C40 20 70 70 104 40", Ui.c("#B9A8FF")), Ui.dpi(110f), Ui.dpi(90f), Gravity.START, 0f, -10f)
        quiet(DotLine(ctx, "M4 42C36 74 66 18 104 56", Ui.c("#FFC48F")), Ui.dpi(110f), Ui.dpi(90f), Gravity.END, 0f, -10f)
        if (wide >= 350f) {
            quiet(TalkWave(ctx, floatArrayOf(6f, 12f, 20f, 28f, 18f, 24f, 12f, 7f), Ui.c("#C9BEFF"), 2.6f, 4f, 1f), -2, -2, Gravity.START, wide * .062f, 70f)
            quiet(TalkWave(ctx, floatArrayOf(7f, 14f, 24f, 16f, 26f, 18f, 10f), Ui.c("#9FE3C3"), 2.6f, 4f, 1f), -2, -2, Gravity.END, wide * .10f, 76f)
        }
        addView(face, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(ROOM) })
        addView(One.x(ctx) { onClose() }, LayoutParams(Ui.dpi(One.ROUND), Ui.dpi(One.ROUND), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(over + 14f); rightMargin = Ui.dpi(One.SIDE) })
    }

    /** [calling]: "voice" / "video" while that call is being made, else "" */
    fun fill(p: JSONObject, calling: String, coins: Long?, rateOf: (String) -> Int, onCall: (String) -> Unit) {
        val ctx = context
        val full = HomeRules.photoOf(p)
        face.set(listOf(full, HomeRules.listPhoto(p, full), MemberPortraits.ofCall("", HomeRules.idOf(p), girl = !GoOnlineMode.isGirl(ctx))))
        col.removeAllViews()

        // never Busy (owner, 23 Nov evening): online is "Online", also on another call — a call then goes to someone else
        val online = HomeRules.isOnline(p); val age = HomeRules.ageOf(p); val city = HomeRules.cityOf(p)
        val verified = HomeRules.isVerified(p)
        val who = One.title(ctx, "${HomeRules.fullName(p).ifEmpty { "Creator" }}${if (age != null) ", $age" else ""}", 28f)
        One.fit(who, resources.displayMetrics.widthPixels - Ui.dpi(One.SIDE * 2 + if (verified) 30f else 0f), 20f)
        if (verified) { who.setCompoundDrawablesWithIntrinsicBounds(null, null, Seal(21f, One.PRI, Color.WHITE), null); who.compoundDrawablePadding = Ui.dpi(7f); who.contentDescription = "${who.text}, verified" }
        col.addView(who, Tf.ll())

        val st = Tf.row(ctx, Gravity.CENTER)
        st.addView(View(ctx).apply { background = Tf.circle(if (online) One.ONLINE else One.TINT2) }, Tf.ll(Ui.dpi(9f), Ui.dpi(9f), r = 6f))
        st.addView(Tf.t(ctx, if (online) "Online" else "Offline", 14.5f, if (online) One.GREEN else One.SUB))
        if (city.isNotEmpty()) {
            st.addView(Tf.t(ctx, "·", 14.5f, One.SUB), Tf.ll(l = 6f, r = 6f))
            st.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.MapPin, One.SUB, 15f)) }, Tf.ll(Ui.dpi(15f), Ui.dpi(15f), r = 4f))
            st.addView(Tf.t(ctx, city, 14.5f, One.SUB, false).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        }
        col.addView(st, Tf.ll(t = 5f))

        // her Reconnect star this month (Go Online, 2 Dec 2026: Silver 15 · Gold 45 · Diamond 90 Reconnects) and her talk time
        val star = p.optString("star"); val week = HomeRules.weekMins(p)
        val chips = Tf.row(ctx, Gravity.CENTER)
        if (star == "silver" || star == "gold" || star == "diamond") chips.addView(Tf.row(ctx, Gravity.CENTER).apply {
            background = GradientBox(when (star) { "gold" -> intArrayOf(Ui.c("#FFE38A"), Ui.c("#F5B400")); "diamond" -> intArrayOf(Ui.c("#E0F2FE"), Ui.c("#DDD6FE")); else -> intArrayOf(Ui.c("#F3F4F6"), Ui.c("#D1D5DB")) }, 99f, vertical = true)
            setPadding(Ui.dpi(5f), 0, Ui.dpi(10f), 0)
            addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(GoOnlineScreen.medal(star), 18f, 18f)) }, Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 4f))
            addView(Tf.t(ctx, GoOnlineScreen.levelLabel(star), 12.5f, when (star) { "gold" -> Ui.c("#5A4300"); "diamond" -> Ui.c("#3B1F8E"); else -> Ui.c("#374151") }))
        }, Tf.ll(Tf.W, Ui.dpi(27f)))
        if (week > 0) chips.addView(Tf.row(ctx, Gravity.CENTER).apply {
            background = Tf.box(One.TINT, 999f)
            setPadding(Ui.dpi(11f), 0, Ui.dpi(12f), 0)
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Headphones, One.DEEP, 14f, 2.4f)) }, Tf.ll(Ui.dpi(14f), Ui.dpi(14f), r = 6f))
            addView(Tf.t(ctx, "${talked(week)} talked this week", 12.5f, One.DEEP))
        }, Tf.ll(Tf.W, Ui.dpi(27f), l = if (chips.childCount > 0) 7f else 0f))
        if (chips.childCount > 0) col.addView(chips, Tf.ll(t = 10f))

        // (Go Online, 2 Dec: a girl who is offline gets no ring — the call goes to someone who is online)
        if (!online) col.addView(Tf.t(ctx, if (HomeRules.genderOf(p) == "f") "Offline now. A call goes to someone who is online." else "Offline now. You can still try to call — they may not pick up.", 13.5f, One.SUB, false).lineH(18f).apply {
            gravity = Gravity.CENTER; background = Tf.box(One.SOFT, 14f); setPadding(Ui.dpi(14f), Ui.dpi(10f), Ui.dpi(14f), Ui.dpi(10f))
        }, Tf.ll(Tf.M, Tf.W, t = 13f))

        val btns = Tf.row(ctx)
        for (t in listOf("voice", "video")) {
            val voice = t == "voice"
            btns.addView(Tf.col(ctx, Gravity.CENTER).apply {
                // (his rule for Home's cards: Voice purple, Video black)
                background = One.btnBg(if (voice) "main" else "black")
                isEnabled = calling.isEmpty()
                contentDescription = "${if (voice) "Voice" else "Video"} call, ${rateOf(t)} coins a minute"
                val a = Tf.row(ctx, Gravity.CENTER)
                if (calling == t) a.addView(TfLoader(ctx, 18f, Color.WHITE), Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 8f))
                else a.addView(ImageView(ctx).apply { setImageDrawable(CallKit.svg(if (voice) CallKit.PHONE else CallKit.CAMERA, 20f, Color.WHITE)) }, Tf.ll(Ui.dpi(20f), Ui.dpi(20f), r = 8f))
                a.addView(Tf.t(ctx, if (voice) "Voice call" else "Video call", 16.5f, Color.WHITE))
                addView(a)
                val b = Tf.row(ctx, Gravity.CENTER)
                b.addView(HD.coin(ctx), Tf.ll(Ui.dpi(14f), Ui.dpi(14f), r = 5f))
                b.addView(Tf.t(ctx, "${rateOf(t)}/min", 13f, Color.WHITE, false))
                addView(b, Tf.ll(t = 3f))
                setOnClickListener { onCall(t) }
                Ui.pressable(this, .97f)
            }, Tf.ll(0, Ui.dpi(60f), 1f, l = if (voice) 0f else 10f))
        }
        col.addView(btns, Tf.ll(Tf.M, Tf.W, t = 15f))
        col.addView(Tf.t(ctx, "${coins?.let { "${Tf.inr(it)} coins" } ?: "…"} · No charge if the call ends in 15 seconds", 12.5f, One.SUB, false).lineH(17f).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 11f))
    }

    /** "14 hours" · "1 hour" · "35 min" */
    private fun talked(m: Double): String = HomeRules.hoursText(m).let { if (it == "1 Hours") "1 hour" else it.replace("Hours", "hours").replace("Min", "min") }

    companion object {
        /** the face, on a phone 390 wide (dp) */
        const val FACE = 232f
        /** the room over the face for its hair */
        const val ROOM = 34f
    }
}
