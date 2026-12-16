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
            val tab = markers.getChildAt(i) as TextView
            tab.isSelected = i == index
            tab.background = rounded(if (tab.isSelected) "#EEE9FF" else "#F6F5FA", 40)
            tab.setTextColor((if (tab.isSelected) "#6031D1" else "#504963").toColorInt())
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
    }
    init {
        orientation = VERTICAL
        val strip = LinearLayout(ctx)
        strip.setPadding(px(26),0,px(26),0)
        pager.isHorizontalScrollBarEnabled = false
        pager.addView(strip)
        addView(pager, LayoutParams(-1,px(790)))
        markers.gravity = Gravity.CENTER
        addView(markers, LayoutParams(-1,px(112)))
        val labels = listOf("Dance","Games","Singing","Share")
        fun card(i:Int, image:Int, title:String, description:String, button:String, accent:String, bg:String, click:(View)->Unit) {
            val tile = FrameLayout(ctx)
            tile.background = rounded(bg,42)
            tile.clipToOutline = true
            val crop = FrameLayout(ctx)
            val w = listOf(668,683,690,675)[i]
            val offset = listOf(129,174,183,162)[i]
            crop.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageResource(image)
            }, FrameLayout.LayoutParams(px(w),px(w*5/4),Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = -px(offset) })
            tile.addView(crop,FrameLayout.LayoutParams(-1,px(546)).apply { topMargin=px(111) })
            fun label(t:TextView, words:String, size:Int, bold:Boolean, color:String) {
                t.text = words
                t.gravity = Gravity.CENTER
                t.setTextColor(color.toColorInt())
                t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(size).toFloat())
                if (bold) t.setTypeface(t.typeface,android.graphics.Typeface.BOLD)
            }
            tile.addView(TextView(ctx).apply {
                label(this,title,46,true,"#241C3D")
            },FrameLayout.LayoutParams(-1,px(111)))
            val hint = if(i==LAST) reward else TextView(ctx)
            label(hint,description,25,false,"#241C3D")
            hint.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            tile.addView(hint,FrameLayout.LayoutParams(px(360),px(133),Gravity.BOTTOM).apply { leftMargin=px(28) })
            tile.addView(TextView(ctx).apply {
                label(this,button,29,true,"#FFFFFF")
                background=rounded(accent,43)
            },FrameLayout.LayoutParams(px(242),px(86),Gravity.BOTTOM or Gravity.RIGHT).apply {
                bottomMargin=px(23)
                rightMargin=px(26)
            })
            tile.isFocusable=true
            tile.foreground=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),null,null)
            tile.setOnClickListener { click(it) }
            strip.addView(tile,LayoutParams(px(668),px(790)).apply { if(i>0) leftMargin=px(16) })
            val tab=TextView(ctx)
            label(tab,labels[i],26,true,"#504963")
            tab.setOnClickListener { pager.smoothScrollTo(i*stride,0) }
            markers.addView(tab,LayoutParams(0,px(82),1f).apply { setMargins(px(6),0,px(6),0) })
        }
        markers.setPadding(px(20),0,px(20),0)
        card(0,R.drawable.tf_feature_0,"Live Dance","Watch dancers live","Watch Live","#5740CF","#EAE6FF") { dance() }
        card(1,R.drawable.tf_feature_1,"Top Games","Memory Match · Solo","Play now","#244DC5","#DDF6FF") { memoryMatch(ctx) }
        card(2,R.drawable.tf_feature_2,"Live Singing","Sing with friends","Join now","#B42762","#FFE5EC") { sing() }
        card(3,R.drawable.tf_feature_3,"Share True Find","","Share","#096A54","#DBF8E9") { share() }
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
