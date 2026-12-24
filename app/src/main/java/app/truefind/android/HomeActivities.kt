package app.truefind.android

import androidx.core.graphics.toColorInt

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import kotlin.math.roundToInt

/** Measurements follow the 720px reference. Keep labels native and rewards server-driven. */
class HomeActivities(ctx: Context, m: Zm, games: (View) -> Unit, share: () -> Unit) : LinearLayout(ctx) {
    private fun px(n: Int) = (resources.displayMetrics.widthPixels * (n / 720f)).roundToInt()
    private val stride = px(668) + px(16)
    private val markers = LinearLayout(ctx)
    private val reward = TextView(ctx)
    private var selected = -1
    private val LAST = 1
    private fun rounded(rgb: String, radius: Int) = GradientDrawable().apply {
        setColor(rgb.toColorInt())
        cornerRadius = px(radius).toFloat()
    }
    private fun updateDots(index: Int) {
        if (selected == index) return
        selected = index
        for (i in 0 until markers.childCount) {
            val dot = (markers.getChildAt(i) as FrameLayout).getChildAt(0)
            dot.background = Tf.box(if (i==index) One.PRI else One.TINT2, 999f)
            dot.layoutParams = FrameLayout.LayoutParams(px(if(i==index) 36 else 14),px(14),Gravity.CENTER)
        }
    }
    private val pager = object : HorizontalScrollView(ctx) {
        private var start = 0
        private var released = false
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                start = (scrollX.toFloat()/stride).roundToInt()
                released = false
            }
            val result = super.dispatchTouchEvent(ev)
            if (!released && (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL)) {
                val dx = scrollX - start*stride
                snap(if (kotlin.math.abs(dx) > stride/6) dx.compareTo(0) else 0)
            }
            return result
        }
        override fun fling(velocityX: Int) { snap(velocityX.compareTo(0)) }
        private fun snap(dir: Int) {
            released = true
            smoothScrollTo((start+dir).coerceIn(0,LAST)*stride,0)
        }
        override fun onScrollChanged(x:Int,y:Int,oldX:Int,oldY:Int) {
            super.onScrollChanged(x,y,oldX,oldY)
            updateDots((x.toFloat()/stride).roundToInt().coerceIn(0,LAST))
        }
    }
    /** Keep artwork at its original proportions; the 4:5 card and its swipe geometry stay unchanged. */
    private data class Poster(
        val image: Int, val title: String, val kicker: String, val subtitle: String, val cta: String,
        val topColor: String, val baseColor: String, val ink: String, val accent: String,
        val sourceTop: Int, val sourceBottom: Int, val buttonColor: String, val buttonInk: String,
        val sideInset: Int = 0
    )
    private fun posterLabel(text: String, size: Int, color: String, bold: Boolean) = TextView(context).apply {
        this.text = text
        setTextColor(color.toColorInt())
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
        typeface = if (bold) Ui.black else Ui.regular
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun posterText(tile: FrameLayout, label: TextView, top: Int, height: Int) {
        tile.addView(label, FrameLayout.LayoutParams(-1, px(height)).apply {
            topMargin = px(top)
            leftMargin = px(20)
            rightMargin = px(20)
        })
    }
    fun setShare(coins: Int) {
        reward.text = if (coins > 0) "Earn $coins coins when a friend buys" else "Invite friends and earn coins"
    }
    init {
        orientation = VERTICAL
        val strip = LinearLayout(ctx)
        strip.setPadding(px(26),0,px(26),0)
        pager.isHorizontalScrollBarEnabled = false
        pager.addView(strip)
        addView(pager, LayoutParams(-1,px(835)))
        markers.gravity = Gravity.CENTER
        addView(markers, LayoutParams(-1,px(76)))
        fun card(i:Int, poster:Poster, click:()->Unit) {
            val title = poster.title
            val tile = FrameLayout(ctx)
            tile.background = rounded("#FFFFFF",34)
            tile.clipToOutline = true
            tile.addView(HomeActivityArtwork(ctx, poster.image, poster.sourceTop, poster.sourceBottom,
                poster.topColor.toColorInt(), poster.baseColor.toColorInt(), poster.sideInset), FrameLayout.LayoutParams(-1,-1))
            // Native headings and CTAs replace the printed ones which would otherwise be cropped
            // or squeezed into the shorter card. The original WebP bytes stay untouched.
            if (poster.kicker.isNotEmpty()) {
                tile.addView(View(ctx).apply { background = rounded(poster.accent, 4) },
                    FrameLayout.LayoutParams(px(138),px(5),Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin=px(14) })
                posterText(tile, posterLabel(poster.kicker, 20, poster.accent, true).apply { letterSpacing=.09f }, 22, 30)
                posterText(tile, One.asTitle(posterLabel(title, 54, poster.ink, true), null), 52, 64)
                posterText(tile, posterLabel(poster.subtitle, 24, poster.ink, false), 115, 34)
            } else {
                posterText(tile, One.asTitle(posterLabel(title, 50, poster.ink, true), null), 34, 63)
                // Always use the current offer, never a stretched or covered printed label.
                reward.apply {
                    gravity=Gravity.CENTER
                    setTextColor(poster.ink.toColorInt())
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(24).toFloat())
                    typeface=Ui.bold
                    includeFontPadding=false
                    maxLines=1
                }
                posterText(tile, reward, 100, 37)
            }
            if (poster.cta.isNotEmpty()) {
                tile.addView(posterLabel(poster.cta, 31, poster.buttonInk, true).apply {
                    typeface = Ui.bold
                    background = rounded(poster.buttonColor, 33)
                }, FrameLayout.LayoutParams(px(452),px(66),Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                    bottomMargin = px(33)
                })
            }
            tile.contentDescription=title
            tile.isFocusable=true
            tile.setOnClickListener { click() }
            strip.addView(tile,LayoutParams(px(668),px(835)).apply { if(i>0) leftMargin=px(16) })
            val hit=FrameLayout(ctx)
            hit.contentDescription=title
            hit.addView(View(ctx))
            hit.setOnClickListener { pager.smoothScrollTo(i*stride,0) }
            markers.addView(hit,LayoutParams(px(74),-1))
        }
        // owner, 22 Dec 2026: singing and dance are among the black Live cards on top now; Games (and Share) stay here
        card(0, Poster(R.drawable.tf_feature_1, "Top Games", "GAMES", "Pick a game and play together.", "Play Now →",
            "#232642", "#515D83", "#FFFFFF", "#99D6F8", 650, 1765, "#FFFFFF", "#10151D", 45)) { games(this) } // owner, 24 Dec 2026: opens the Games page (Heart Chase Boxes is back; Memory Match is there too)
        card(1, Poster(R.drawable.tf_feature_3, "Share True Find", "", "", "Share →",
            "#E2FAE4", "#D5F6D9", "#10233B", "#10233B", 420, 1760, "#08602F", "#FFFFFF")) { share() }
        setShare(0)
        updateDots(0)
    }
}

/** Memory Match (a small game for one): from the Games page (owner, 24 Dec 2026) */
object MemoryMatch {
    fun show(ctx: Context) {
        fun px(n: Int) = (ctx.resources.displayMetrics.widthPixels * (n / 720f)).roundToInt()
        val board = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val score = Tf.t(ctx, "", 14.5f, One.SUB, false).apply { gravity = Gravity.CENTER }
        board.addView(score,LinearLayout.LayoutParams(-1,px(80)))
        val cells = mutableListOf<TextView>()
        val deck = (listOf("★","♥","♫","☀","◆","☂") + listOf("★","♥","♫","☀","◆","☂")).shuffled()
        var first = -1
        var pairs = 0
        var moves = 0
        var waiting = false
        fun flip(i:Int, open:Boolean) {
            cells[i].apply {
                text = if (open) deck[i] else "?"
                contentDescription = if (open) deck[i] else "Hidden tile ${i+1}"
                background = Tf.box(if (open) One.TINT else One.PRI, 14f)
                setTextColor(if (open) One.DEEP else Color.WHITE)
                isClickable = !open
            }
        }
        score.text = "Find all 6 pairs"
        repeat(3) {
            val row = LinearLayout(ctx)
            board.addView(row,LinearLayout.LayoutParams(-1,px(124)))
            repeat(4) {
                val i = cells.size
                val cell = TextView(ctx).apply {
                    gravity = Gravity.CENTER
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(46).toFloat())
                    isFocusable = true
                }
                cells.add(cell)
                row.addView(cell,LinearLayout.LayoutParams(0,-1,1f).apply { setMargins(px(6),px(6),px(6),px(6)) })
                flip(i,false)
                cell.setOnClickListener {
                    if (waiting || first == i) return@setOnClickListener
                    flip(i,true)
                    val prev = first
                    if (prev < 0) { first = i; return@setOnClickListener }
                    first = -1
                    moves++
                    if (deck[prev] == deck[i]) pairs++ else {
                        waiting = true
                        board.postDelayed({ flip(prev,false); flip(i,false); waiting=false },750L)
                    }
                    score.text = if (pairs == 6) "You won in $moves moves!" else "$pairs / 6 pairs   ·   $moves moves"
                }
            }
        }
        OneDialog(ctx, "Memory Match", body = board) { close -> listOf(One.btn(ctx, "Close", "second") { close() }, One.btn(ctx, "Play again") { close(); show(ctx) }) }.show()
    }

}
