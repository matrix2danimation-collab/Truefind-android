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
    private val stride = px(648) + px(16)
    private val markers = LinearLayout(ctx)
    private val reward = TextView(ctx)
    private var selected = -1
    // owner, 16 Dec 2026: the Top Games card is gone (all old games removed; a new game comes later): 3 cards
    private val LAST = 2
    private fun rounded(rgb: String, radius: Int) = GradientDrawable().apply {
        setColor(rgb.toColorInt())
        cornerRadius = px(radius).toFloat()
    }
    private fun updateDots(index: Int) {
        if (selected == index) return
        selected = index
        for (i in 0 until markers.childCount) {
            val dot = (markers.getChildAt(i) as FrameLayout).getChildAt(0)
            dot.background = rounded(if (i == index) "#6C3BEF" else "#DDD9E8", 9)
            dot.layoutParams = FrameLayout.LayoutParams(px(if (i == index) 36 else 14),px(14),Gravity.CENTER)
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
        strip.setPadding(px(40),0,px(16),0)
        pager.isHorizontalScrollBarEnabled = false
        pager.addView(strip)
        addView(pager, LayoutParams(-1,px(759)))
        markers.gravity = Gravity.CENTER
        addView(markers, LayoutParams(-1,px(76)))
        fun card(i:Int, image:Int, title:String, description:String, button:String, accent:String, bg:String, click:(View)->Unit) {
            val tile = FrameLayout(ctx)
            tile.background = rounded(bg,30)
            tile.clipToOutline = true
            tile.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageResource(image)
            }, FrameLayout.LayoutParams(-1,px(648),Gravity.BOTTOM))
            fun line(view:TextView, words:String, size:Int, y:Int, height:Int, cta:Boolean=false) {
                view.text = words
                view.gravity = Gravity.CENTER
                view.setTextColor(if (cta) Color.WHITE else "#241C3D".toColorInt())
                view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(size).toFloat())
                if (size>28) view.setTypeface(view.typeface,android.graphics.Typeface.BOLD)
                if (cta) view.background = rounded(accent,42)
                tile.addView(view, FrameLayout.LayoutParams(if(cta) px(360) else -1,px(height),Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin=px(y) })
            }
            line(TextView(ctx),title,46,8,61)
            line(if(i==LAST) reward else TextView(ctx),description,26,67,40)
            line(TextView(ctx),button,30,642,82,true)
            tile.setOnClickListener { click(it) }
            strip.addView(tile,LayoutParams(px(648),px(759)).apply { if(i>0) leftMargin=px(16) })
            val hit = FrameLayout(ctx)
            hit.contentDescription = title
            hit.addView(View(ctx))
            hit.setOnClickListener { pager.smoothScrollTo(i*stride,0) }
            markers.addView(hit,LayoutParams(m.pi(36f),-1))
        }
        card(0,R.drawable.tf_soft_dance,"Live Dance","Watch your favourite moves","Watch Live","#4547BE","#BFC9FE") { dance() }
        card(1,R.drawable.tf_soft_singing,"Live Singing","Sing along with friends","Join Singing","#B42762","#FCC6D6") { sing() }
        card(2,R.drawable.tf_soft_share,"Share True Find","","Share","#096A54","#C5EDD5") { share() }
        setShare(0)
        updateDots(0)
    }
}
