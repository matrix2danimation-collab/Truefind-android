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
    fun setShare(coins: Int) {
        reward.text = if (coins > 0) "Earn $coins coins when a friend buys" else "Invite friends and earn coins"
        // The supplied image already contains the exact 10-coin copy.
        // Show the native override only when the live referral offer differs.
        reward.visibility = if (coins == 10) GONE else VISIBLE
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
        fun card(i:Int, image:Int, title:String, click:()->Unit) {
            val tile = FrameLayout(ctx)
            tile.background = rounded("#FFFFFF",34)
            tile.clipToOutline = true
            tile.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageResource(image)
            },FrameLayout.LayoutParams(-1,-1))
            if(i==LAST) {
                // Cover the printed referral amount with the current server offer.
                reward.gravity=Gravity.CENTER
                reward.setTextColor("#10142C".toColorInt())
                reward.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(25).toFloat())
                reward.setTypeface(null, android.graphics.Typeface.BOLD)
                reward.maxLines=1
                // New Share art's subtitle occupies y=310–374 out of 2048.
                // Keep the title and portrait untouched when the server changes the offer.
                reward.background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf("#7BE3A2".toColorInt(),"#B3EDBC".toColorInt(),"#DCF9D4".toColorInt(),"#BDF4C5".toColorInt(),"#8DE8AD".toColorInt()))
                tile.addView(reward,FrameLayout.LayoutParams(-1,px(28)).apply { topMargin=px(126) })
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
        card(0,R.drawable.tf_feature_2,"Live Singing") { sing() }
        card(1,R.drawable.tf_feature_1,"Top Games") { memoryMatch(ctx) }
        card(2,R.drawable.tf_feature_0,"Live Dance") { dance() }
        card(3,R.drawable.tf_feature_3,"Share True Find") { share() }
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
