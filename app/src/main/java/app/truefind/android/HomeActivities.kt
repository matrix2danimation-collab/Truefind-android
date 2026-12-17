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
class HomeActivities(ctx: Context, m: Zm, games: (View) -> Unit, share: () -> Unit,
                     dance: () -> Unit, sing: () -> Unit) : LinearLayout(ctx) {
    private fun px(n: Int) = (resources.displayMetrics.widthPixels * (n / 720f)).roundToInt()
    private val stride = px(668) + px(16)
    private val markers = LinearLayout(ctx)
    private val reward = TextView(ctx)
    private var selected = -1
    private val LAST = 3
    private fun rounded(rgb: String, radius: Int) = GradientDrawable().apply {
        setColor(rgb.toColorInt())
        cornerRadius = px(radius).toFloat()
    }
    private fun updateDots(index: Int) {
        if (selected == index) return
        selected = index
        for (i in 0 until markers.childCount) {
            val dot = (markers.getChildAt(i) as FrameLayout).getChildAt(0)
            dot.background = rounded(if (i==index) "#6C3BEF" else "#DDD9E8",9)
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
                posterText(tile, posterLabel(title, 54, poster.ink, true), 52, 64)
                posterText(tile, posterLabel(poster.subtitle, 24, poster.ink, false), 115, 34)
            } else {
                posterText(tile, posterLabel(title, 50, poster.ink, true), 34, 63)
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
        card(0, Poster(R.drawable.tf_feature_2, "Live Singing", "SINGING ROOMS", "Listen in or grab the mic.", "Join Singing →",
            "#FFE7ED", "#FCD5DF", "#68143D", "#94315F", 650, 1790, "#FFF7FA", "#68143D")) { sing() }
        card(1, Poster(R.drawable.tf_feature_1, "Top Games", "GAMES", "Pick a game and play together.", "Play Now →",
            "#232642", "#515D83", "#FFFFFF", "#99D6F8", 650, 1765, "#FFFFFF", "#10151D", 45)) { memoryMatch(ctx) }
        card(2, Poster(R.drawable.tf_feature_0, "Live Dance", "DANCE ROOMS", "Catch a performance or take the stage.", "JOIN ROOM →",
            "#FFF9E7", "#FFF2D8", "#57300E", "#A16C27", 355, 1780, "#FFFFFF", "#57300E")) { dance() }
        card(3, Poster(R.drawable.tf_feature_3, "Share True Find", "", "", "Share →",
            "#E2FAE4", "#D5F6D9", "#10233B", "#10233B", 420, 1760, "#08602F", "#FFFFFF")) { share() }
        setShare(0)
        updateDots(0)
    }

    private fun memoryMatch(ctx: Context) {
        val board = LinearLayout(ctx).apply {
            orientation = VERTICAL
            setPadding(px(30),px(16),px(30),px(12))
        }
        val score = TextView(ctx).apply { gravity = Gravity.CENTER }
        board.addView(score,LayoutParams(-1,px(80)))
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
                background = rounded(if(open) "#EAE6FF" else "#6031D1",24)
                setTextColor(if(open) "#43239A".toColorInt() else Color.WHITE)
                isClickable = !open
            }
        }
        score.text = "Find all 6 pairs"
        repeat(3) {
            val row = LinearLayout(ctx)
            board.addView(row,LayoutParams(-1,px(124)))
            repeat(4) {
                val i = cells.size
                val cell = TextView(ctx).apply {
                    gravity = Gravity.CENTER
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(46).toFloat())
                    isFocusable = true
                }
                cells.add(cell)
                row.addView(cell,LayoutParams(0,-1,1f).apply { setMargins(px(6),px(6),px(6),px(6)) })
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
        android.app.AlertDialog.Builder(ctx).setTitle("Memory Match").setView(board)
            .setNegativeButton("Close",null).setPositiveButton("Play again") { _, _ -> memoryMatch(ctx) }.show()
    }
}
