package app.truefind.android

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/** A host is seat zero. The other captain is seat one. Vacancies never reorder a team. */
internal object DanceTeams {
    const val MODE = "team"
    const val GUESTS = 9
    fun team(seat: Int) = if (seat % 2 == 0) "Team A" else "Team B"
    fun position(side: Int, rowIndex: Int) = 2 * rowIndex + side
    fun valid(seat: Int) = seat in 1..GUESTS
}

/** Static stage artwork. The video surfaces, names and actions remain separate native views. */
internal class DanceMarquee(ctx: Context, private val footer: Boolean = false) : View(ctx) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gold = Color.parseColor("#FFD071")
    private val pink = Color.parseColor("#FF50CC")
    private val violet = Color.parseColor("#CA70FF")
    private val font = Typeface.create("cursive", Typeface.BOLD)
    private val lead = if (footer) 47f else 4f
    private val end = if (footer) 195f else 126f
    private val lights = Array(2) { index ->
        val hue = if (index == 0) pink else violet
        LinearGradient(lead, 0f, end, 0f, intArrayOf(Color.TRANSPARENT, hue, Color.WHITE, hue, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    }
    private val titleLight = LinearGradient(0f,32f,0f,62f,Color.WHITE,gold,Shader.TileMode.CLAMP)
    private val spectrum = intArrayOf(2,3,6,4,9,7,11,4,6,9,5,3,7,5,4,2,1)
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val h = if (footer) 43f else 74f
        c.save()
        c.scale(width / 400f, height / h)
        val base = if (footer) 25f else 67f
        pen.reset(); pen.isAntiAlias = true
        for (i in 0..1) {
            c.save()
            if (i == 1) { c.translate(400f,0f); c.scale(-1f,1f) }
            val color = if (i == 0) pink else violet
            pen.shader = lights[i]
            pen.setShadowLayer(5f,0f,0f,color)
            c.drawRoundRect(lead,base,end,base+1.4f,1f,1f,pen)
            pen.shader = null
            pen.color = color
            pen.setShadowLayer(3f,0f,0f,color)
            for ((j,v) in spectrum.withIndex()) {
                val x = lead + (if(footer) 42f else 27f) + 4.6f*j
                for (n in 1..v) {
                    pen.alpha = 238 - 9*n
                    c.drawRoundRect(x,base-2.2f*n,x+3.4f,base-2.2f*n+1.4f,.5f,.5f,pen)
                }
            }
            pen.alpha = 255
            pen.typeface = Typeface.DEFAULT_BOLD
            pen.textSize = if(footer) 20f else 24f
            pen.setShadowLayer(6f,0f,0f,color)
            c.save(); c.rotate(-12f,lead+53f,base-24f)
            c.drawText("♫",lead+40f,base-24f,pen); c.restore()
            if (!footer) { pen.textSize=15f; c.drawText("♪",128f,23f,pen) }
            c.restore()
        }
        c.save(); c.translate(200f,if (footer) 18f else 15f)
        if (!footer) c.rotate(17f)
        pen.style=Paint.Style.STROKE; pen.strokeWidth=1.5f; pen.color=violet
        pen.setShadowLayer(6f,0f,0f,if (footer) violet else pink)
        c.drawArc(-19f,-15f,19f,22f,174f,192f,false,pen)
        pen.color=Color.WHITE; pen.strokeWidth=2f; pen.strokeCap=Paint.Cap.ROUND
        c.drawRoundRect(-6f,-10f,6f,7f,6f,6f,pen)
        for(i in -2..2) c.drawLine(-4f,i*2.7f-1f,4f,i*2.7f-1f,pen)
        c.drawArc(-10f,-7f,10f,12f,0f,180f,false,pen)
        c.drawLine(0f,12f,0f,19f,pen); c.drawLine(-5f,19f,5f,19f,pen)
        if(footer) {
            pen.style=Paint.Style.FILL
            c.drawRoundRect(-21f,-1f,-15f,10f,3f,3f,pen)
            c.drawRoundRect(15f,-1f,21f,10f,3f,3f,pen)
        }
        c.restore()
        if (!footer) {
            pen.style=Paint.Style.FILL; pen.typeface=font
            pen.textAlign=Paint.Align.CENTER; pen.textSize=39f
            pen.textSize*=min(1f,188f/pen.measureText("Live Dance"))
            pen.setShadowLayer(7f,0f,1f,pink)
            pen.shader=titleLight
            c.drawText("Live Dance",200f,57f,pen)
        }
        c.restore()
    }
}

internal object DanceArena {
    fun background() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Ui.c("#560963"),Ui.c("#260635"),Ui.c("#49064E"),Ui.c("#260531"),Ui.c("#3B074B")))

    private fun trim(ctx: Context, a: Boolean, radius: Float): FrameLayout = FrameLayout(ctx).apply {
        val glow = if (a) "#FF1287" else "#9222FF"
        background = GradientDrawable(GradientDrawable.Orientation.TR_BL,
            intArrayOf(Ui.c(glow),Color.WHITE,Ui.c(glow),Ui.c(if(a)"#FFC7F1" else "#E5C5FF"),Ui.c(glow))).apply {
            cornerRadius = Ui.dp(radius)
        }
        val pad = Ui.dpi(1.6f)
        setPadding(pad,pad,pad,pad)
        elevation = Ui.dp(4f)
        outlineSpotShadowColorCompat(Ui.c(glow))
    }

    fun board(ctx: Context, slot: (Int) -> View): FrameLayout {
        val outer = FrameLayout(ctx)
        val stage = LinearLayout(ctx).apply { orientation=LinearLayout.HORIZONTAL }
        outer.addView(stage, DK.flp(l=5f,r=5f,t=5f,b=3f))
        for(side in 0..1) {
            val a = side == 0
            val line = LinearLayout(ctx).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER_HORIZONTAL }
            val head=DK.t(ctx,DanceTeams.team(side),16f,Color.WHITE).apply {
                gravity=Gravity.CENTER
                val hi = if(a) "#FF4AB3" else "#9B4FFF"
                val lo = if(a) "#B0005E" else "#4701B4"
                background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Ui.c(hi),Ui.c(lo))).apply {
                    cornerRadius=Ui.dp(19f); setStroke(Ui.dpi(1.4f),Ui.c(if(a)"#FFBCE2" else "#E1B4FF"))
                }
                setCompoundDrawablesRelativeWithIntrinsicBounds(DIcon(DIcon.USERS,Color.WHITE,17f),null,null,null)
                compoundDrawablePadding=Ui.dpi(6f)
                setPadding(Ui.dpi(15f),0,Ui.dpi(15f),0)
            }
            line.addView(head,DK.llp(DK.WRAP,Ui.dpi(34f),b=1f))
            val frame=trim(ctx,a,18f)
            val panel=LinearLayout(ctx).apply {
                orientation=LinearLayout.VERTICAL
                background=DK.grad(intArrayOf(Ui.c(if(a)"#BF035F" else "#690ACE"),Ui.c(if(a)"#720448" else "#410580")),17f)
                val pad=Ui.dpi(2f);setPadding(pad,pad,pad,pad)
            }
            frame.addView(panel,DK.flp())
            line.addView(frame,DK.llp(DK.MATCH,0,1f))
            fun cell(i:Int):View {
                val shell=trim(ctx,a,if(i==0) 15f else 12f)
                val content=slot(DanceTeams.position(side,i))
                content.background=DK.grad(intArrayOf(Ui.c(if(a)"#641145" else "#48118C"),Ui.c("#250731")),if(i==0) 14f else 11f)
                DK.roundClip(content,if(i==0) 14f else 11f)
                shell.addView(content,DK.flp())
                return shell
            }
            panel.addView(cell(0),DK.llp(DK.MATCH,0,1.62f,b=3f))
            for(row in 0..1) {
                val seats=LinearLayout(ctx).apply { orientation=LinearLayout.HORIZONTAL }
                for(j in 0..1) seats.addView(cell(1+row*2+j),DK.llp(0,DK.MATCH,1f,l=if(j==1) 3f else 0f))
                panel.addView(seats,DK.llp(DK.MATCH,0,1f,t=if(row==1) 3f else 0f))
            }
            stage.addView(line,DK.llp(0,DK.MATCH,1f,l=if(a) 0f else 3f,r=if(a) 3f else 0f))
        }
        val vs=DK.t(ctx,"VS",19f,Ui.c("#FFF3AA")).apply {
            gravity=Gravity.CENTER;typeface=Typeface.create(Ui.bold,Typeface.BOLD_ITALIC)
            background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Ui.c("#B7376E"),Ui.c("#550644"))).apply {
                shape=GradientDrawable.OVAL;setStroke(Ui.dpi(1.5f),Ui.c("#FFBD46"))
            }
            setShadowLayer(Ui.dp(4f),0f,0f,Ui.c("#FF9933")); elevation=Ui.dp(7f)
        }
        outer.addView(vs,DK.flp(Ui.dpi(42f),Ui.dpi(42f),Gravity.TOP or Gravity.CENTER_HORIZONTAL,t=12f))
        outer.addView(Ui.text(ctx,"👑",17f,Color.WHITE,false).apply { gravity=Gravity.CENTER; elevation=Ui.dp(8f) },
            DK.flp(Ui.dpi(30f),Ui.dpi(20f),Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        return outer
    }
}
