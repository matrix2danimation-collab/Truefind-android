package app.truefind.android

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.*
import androidx.core.graphics.toColorInt
import kotlin.math.abs
import kotlin.math.roundToInt

/** Native Home activity cards, with the Share strip remaining the single Share entry. */
@Suppress("UNUSED_PARAMETER")
class HomeActivities(ctx: Context, m: Zm, games: (View) -> Unit, share: () -> Unit,
                     dance: () -> Unit, sing: () -> Unit) : LinearLayout(ctx) {
    private val accent = "#6C3BEF".toColorInt()
    private val ink = "#231A35".toColorInt()
    private val titles = listOf("Live Singing", "Top Games", "Live Dance")
    private val captions = listOf("Listen in or take the mic", "Play solo or with a friend", "Catch a live performance")
    private val actions = listOf("Open Singing", "Play Games", "Watch Live")
    private val hues = listOf("#B22469", "#4638AD", "#006B62").map { it.toColorInt() }
    private val tones = listOf("#FBE6EF", "#EAF0FA", "#E0F5EC").map { it.toColorInt() }
    private val images = listOf(R.drawable.home_preview_singing,R.drawable.home_preview_games,R.drawable.home_preview_dance)
    private val pressActions = listOf<(View) -> Unit>({ sing() }, games, { dance() })
    private val rail = LinearLayout(ctx)
    private val dots = LinearLayout(ctx)
    private var stride = 1
    private var slot = 6
    private var shown = -1
    private var finger = false
    private var started = 0
    private var snapped = false
    private var resetAt = 0L
    private val visibleBounds = android.graphics.Rect()
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun fill(c:Int, radius:Int, edge:Int=Color.TRANSPARENT) = GradientDrawable().apply{
        setColor(c);cornerRadius=dp(radius).toFloat()
        if(edge!=Color.TRANSPARENT)setStroke(dp(1),edge)
    }
    private fun nextAllowed(): Boolean {
        if (!isAttachedToWindow || !hasWindowFocus() || windowVisibility != VISIBLE || finger) return false
        if ((context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true) return false
        if (Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f) == 0f) return false
        return getGlobalVisibleRect(visibleBounds) && visibleBounds.height() >= dp(188)
    }
    private val auto:Runnable = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            if(nextAllowed() && SystemClock.uptimeMillis() >= resetAt) select(slot+1)
            else postDelayed(this,350L)
        }
    }
    private fun arm() {
        resetAt=SystemClock.uptimeMillis()+4000L
        removeCallbacks(auto)
        if(isAttachedToWindow)postDelayed(auto,4000L)
    }
    private val settle = Runnable {
        if(slot !in 3..11) {
            slot=6+slot.mod(3)
            pager.scrollTo(slot*stride,0)
        }
        displaySelection()
    }
    private fun select(target:Int) {
        slot=target.coerceIn(0,14)
        val reduce = Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)==0f
        if(reduce)pager.scrollTo(slot*stride,0) else pager.smoothScrollTo(slot*stride,0)
        displaySelection()
        removeCallbacks(settle)
        postDelayed(settle,420L)
        arm()
    }
    private val pager:HorizontalScrollView = object : HorizontalScrollView(ctx) {
        override fun dispatchTouchEvent(event:MotionEvent):Boolean {
            if(event.actionMasked==MotionEvent.ACTION_DOWN) {
                finger=true; started=(scrollX.toFloat()/stride).roundToInt(); snapped=false
                removeCallbacks(auto); removeCallbacks(settle)
            }
            val handled=super.dispatchTouchEvent(event)
            if(event.actionMasked==MotionEvent.ACTION_UP||event.actionMasked==MotionEvent.ACTION_CANCEL) {
                finger=false
                if(!snapped && slot==started) {
                    val moved=scrollX-started*stride
                    select(started+if(event.actionMasked==MotionEvent.ACTION_UP && abs(moved)>stride/5)moved.compareTo(0) else 0)
                } else arm()
            }
            return handled
        }
        override fun fling(velocityX:Int) {
            snapped=true;select(started+velocityX.compareTo(0))
        }
        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
            super.onSizeChanged(w,h,oldw,oldh)
            if(w<=dp(120) || w==oldw) return
            val width=w-dp(64)
            val gap=dp(10)
            stride=width+gap
            rail.setPadding((w-width)/2,0,(w-width)/2,0)
            for(i in 0 until rail.childCount) rail.getChildAt(i).layoutParams=LinearLayout.LayoutParams(width,-1).apply{if(i>0)leftMargin=gap}
            post { scrollTo(slot*stride,0);displaySelection() }
        }
    }
    private fun label(s:String,sp:Float,c:Int,bold:Boolean=false) = TextView(context).apply {
        text=s;setTextSize(sp);setTextColor(c);typeface=if(bold) Ui.bold else Ui.regular;includeFontPadding=false
    }
    private fun displaySelection() {
        if(shown==slot) return
        shown=slot
        for(i in 0 until 15) rail.getChildAt(i).importantForAccessibility =
            if(i==slot) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        for(j in 0..2) {
            val chosen=j==slot.mod(3)
            val marker=dots.getChildAt(j) as FrameLayout
            marker.isSelected=chosen
            marker.getChildAt(0).apply {
                background=fill(if(chosen)accent else "#D5CDE5".toColorInt(),12)
                layoutParams=FrameLayout.LayoutParams(dp(if(chosen)20 else 7),dp(6),Gravity.CENTER)
            }
        }
    }
    private fun tile(i:Int,index:Int): LinearLayout {
        val card=LinearLayout(context).apply{
            orientation=VERTICAL;background=fill(Color.WHITE,20,"#E7E0EF".toColorInt())
            setPadding(dp(15),dp(14),dp(15),dp(10))
        }
        val plate=FrameLayout(context).apply { background=fill(tones[i],15);clipToOutline=true }
        val avatar=ImageView(context).apply {
            setImageResource(images[i]);scaleType=ImageView.ScaleType.FIT_END
            importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        plate.addView(avatar,FrameLayout.LayoutParams(dp(118),dp(132),Gravity.END or Gravity.BOTTOM).apply{rightMargin=dp(4)})
        plate.addView(label(titles[i],20f,ink,true).apply { maxLines=2 },FrameLayout.LayoutParams(dp(142),-2,Gravity.START or Gravity.TOP).apply{leftMargin=dp(12);topMargin=dp(13)})
        plate.addView(label(captions[i],13f,hues[i]).apply { maxLines=2 },FrameLayout.LayoutParams(dp(123),-2,Gravity.START or Gravity.CENTER_VERTICAL).apply{leftMargin=dp(12);topMargin=dp(19)})
        card.addView(plate,LayoutParams(-1,0,1f))
        val cta=label(actions[i]+"  →",14f,accent,true).apply{
            gravity=Gravity.START or Gravity.CENTER_VERTICAL;setPadding(dp(10),0,dp(8),0)
            maxLines=1;isFocusable=true
            background=RippleDrawable(ColorStateList.valueOf(0x226C3BEF),fill("#F2ECFF".toColorInt(),12),null)
            setOnClickListener { if(slot==index)pressActions[i](it) else select(index) }
        }
        card.addView(cta,LayoutParams(-1,dp(48)).apply{topMargin=dp(8)})
        card.setOnClickListener { if(slot!=index)select(index) }
        card.isFocusable=false
        return card
    }
    init {
        orientation=VERTICAL
        addView(label("Play & go live",18f,ink,true), LayoutParams(-1,-2).apply{leftMargin=dp(18);bottomMargin=dp(10)})
        pager.isHorizontalScrollBarEnabled=false
        pager.overScrollMode=OVER_SCROLL_NEVER
        pager.addView(rail,FrameLayout.LayoutParams(-2,-1))
        addView(pager,LayoutParams(-1,dp(214)))
        repeat(15){index->rail.addView(tile(index%3,index),LayoutParams(dp(270),-1))}
        dots.gravity=Gravity.CENTER
        repeat(3){i->
            val hit=FrameLayout(ctx).apply{
                contentDescription=titles[i]
                isFocusable=true
                addView(View(ctx))
                setOnClickListener { val k=(i-slot.mod(3)).mod(3); if(k!=0)select(slot+if(k==2)-1 else 1) }
            }
            dots.addView(hit,LayoutParams(dp(48),-1))
        }
        addView(dots,LayoutParams(-1,dp(48)))
        displaySelection()
    }
    fun setShare(coins:Int) = Unit
    override fun onAttachedToWindow(){super.onAttachedToWindow();arm()}
    override fun onDetachedFromWindow(){removeCallbacks(auto);removeCallbacks(settle);super.onDetachedFromWindow()}
    override fun onWindowFocusChanged(hasWindowFocus:Boolean){super.onWindowFocusChanged(hasWindowFocus);arm()}
}
