package cn.maple.maple_event_helper.overlay

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import cn.maple.maple_event_helper.solver.PlanSummary
import android.view.*
import android.widget.*
import cn.maple.maple_event_helper.*
import cn.maple.maple_event_helper.solver.Move
import cn.maple.maple_event_helper.solver.TapGate
import cn.maple.maple_event_helper.vision.Grid
import kotlin.math.*
import android.view.WindowManager.LayoutParams as Params

class HintOverlay(
    private val ctx: Context,
    private val onPause: (Boolean) -> Unit,
    private val stop: () -> Unit,
    private val requestDiagnostic: () -> Unit,
    requestFrames: (Long) -> Unit
) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private fun dp(n: Int) = (n*ctx.resources.displayMetrics.density).roundToInt()
    private fun params(width: Int,height: Int,flags: Int = 0) =
        Params(width,height,Params.TYPE_APPLICATION_OVERLAY,
            Params.FLAG_NOT_FOCUSABLE or Params.FLAG_LAYOUT_IN_SCREEN or flags,PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = Params.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }
    private val tap = BoardTap(ctx,wm,params(1,1,Params.FLAG_NOT_TOUCH_MODAL),requestFrames) { redraw() }
    private fun redraw() { hints.invalidate() }
    private var opening: PlanSummary? = null
    private var progress: PlanSummary? = null
    private var previewUntil = 0L
    private data class Diagnostic(val image: Bitmap?, val detail: String, val stats: String)
    @Volatile private var diagnostic: Diagnostic? = null
    val diagnosticVisible get() = diagnostic != null
    private var awaitingDiagnostic = false
    private val hints = object : View(ctx) {
        override fun onDraw(canvas: Canvas) {
            diagnostic?.let { drawDiagnostic(canvas,it); return }
            val g = grid ?: return
            val summary = progress ?: opening
            if (summary != null && move != null && SystemClock.uptimeMillis() < previewUntil) {
                drawSummary(canvas,g,summary)
                return
            }
            progress?.let { drawProgress(canvas,g,it) }
            val m = move ?: return
            tap.status?.let { status ->
                val right = width*.98f
                val left = max(width*.73f,g.xAt(12)+g.dx*.65f)
                val unit = min((right-left)/7f,height*.045f)
                if (unit>0) {
                    val y=height*.735f
                    val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xff15142f.toInt() }
                    canvas.drawRoundRect(RectF(left,y-unit,right,y+unit),unit,unit,ink)
                    ink.textAlign=Paint.Align.CENTER
                    ink.color=0xff8fffd7.toInt()
                    ink.textSize=unit
                    ink.isFakeBoldText=true
                    canvas.drawText(status,(left+right)/2,y+.34f*unit,ink)
                }
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = min(dp(ctx.prefs.getInt("width",3)).toFloat(),g.dx*.09f)
            }
            val colors = intArrayOf(0xffffcc50.toInt(),0xff40dcef.toInt(),0xffff80cd.toInt())
            val accent = colors[ctx.prefs.getInt("color",0)]
            for ((index,i) in m.cells.withIndex()) {
                val x = g.xAt(i)
                val y = g.yAt(i)
                val radius = min(g.dx,g.dy)*.31f
                paint.color = when(index) {
                    0 -> 0xff39ff96.toInt()
                    m.cells.lastIndex -> 0xffff616d.toInt()
                    else -> accent
                }
                canvas.drawCircle(x,y,radius,paint)
                if (index == m.cells.lastIndex) continue
                val j = m.cells[index+1]
                val u = sign(g.xAt(j)-x)
                val v = sign(g.yAt(j)-y)
                val ex = g.xAt(j)-u*radius
                val ey = g.yAt(j)-v*radius
                paint.color = accent
                canvas.drawLine(x+u*radius,y+v*radius,ex,ey,paint)
                for (side in listOf(-1,1)) {
                    canvas.drawLine(ex,ey,ex-(u*.48f+side*v*.35f)*radius,
                        ey-(v*.48f+side*u*.35f)*radius,paint)
                }
            }
        }
    }
    private val hideDiagnostic = Runnable {
        diagnostic=null
        awaitingDiagnostic=false
        hints.invalidate()
    }

    private val noFrame = Runnable {
        if (awaitingDiagnostic) showDiagnostic(null,"未收到可分析的横屏画面","请确认已横屏，并重新共享整个屏幕")
    }

    fun showDiagnostic(image: Bitmap?, detail: String, stats: String) {
        if (!awaitingDiagnostic) return
        hints.removeCallbacks(noFrame)
        awaitingDiagnostic=false
        tap.reset()
        diagnostic=Diagnostic(image,detail,stats)
        hints.removeCallbacks(hideDiagnostic)
        hints.postDelayed(hideDiagnostic,7000)
        hints.invalidate()
    }

    private fun drawDiagnostic(canvas: Canvas, d: Diagnostic) {
        val unit=min(canvas.height*.04f,canvas.width*.021f)
        val x=canvas.width*.05f
        val y=canvas.height*.09f
        val width=unit*19f
        val img=d.image
        val height=if (img!=null) width*img.height/img.width else 0f
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color=0xff11142b.toInt()
        canvas.drawRoundRect(RectF(x-unit,y-unit,x+width+unit,y+height+5.3f*unit),unit,unit,p)
        p.color=0xff8fffd7.toInt()
        p.textSize=unit
        p.isFakeBoldText=true
        canvas.drawText("取帧诊断  ·  v1.3.2",x,y+.65f*unit,p)
        if (img!=null) canvas.drawBitmap(img,null,RectF(x,y+unit*1.25f,x+width,y+unit*1.25f+height),p)
        p.isFakeBoldText=false
        p.color=Color.WHITE
        p.textSize=unit*.82f
        canvas.drawText(d.detail,x,y+height+unit*2.65f,p)
        canvas.drawText(d.stats,x,y+height+unit*4.1f,p)
    }

    // Keep the remaining plan visible below the tap prompt, outside the board.
    private fun drawProgress(canvas: Canvas, g: Grid, plan: PlanSummary) {
        val right = canvas.width * .98f
        val left = max(g.xAt(12) + g.dx * .63f, canvas.width * .73f)
        val unit = min((right-left)/13f,canvas.height*.035f)
        if (unit <= 0) return
        val y = canvas.height*.86f
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            color = 0xff15142f.toInt()
            textSize = unit
        }
        canvas.drawRoundRect(RectF(left,y-1.5f*unit,right,y+1.5f*unit),unit*.6f,unit*.6f,ink)
        ink.color = if (plan.clears && !plan.overtime) 0xff8fffd7.toInt() else 0xffffd581.toInt()
        val center = (left+right)/2
        val title = if (plan.unknown > 0 && plan.steps == 0) "有 ${plan.unknown} 格未认出"
            else "${plan.label} · 余${plan.steps}步"
        canvas.drawText(title,center,y-.18f*unit,ink)
        ink.color = Color.WHITE
        ink.textSize = unit*.88f
        val detail = when {
            plan.unknown > 0 && plan.steps == 0 -> "请检查遮挡或重新校准"
            plan.unknown > 0 -> "已识别 ${plan.stars-plan.unknown}/${plan.stars} 个数字"
            plan.overtime && plan.clears -> "按当前速度可能超时"
            plan.bonus != null -> "预计时间奖励 +${plan.bonus} 分"
            else -> "覆盖剩余 ${plan.covered}/${plan.stars} 格"
        }
        canvas.drawText(detail,center,y+unit,ink)
    }

    private fun drawSummary(canvas: Canvas, g: Grid, summary: PlanSummary) {
        val right = canvas.width * .98f
        val left = max(g.xAt(12) + g.dx * .63f, canvas.width * .73f)
        val span = right - left
        if (span <= 0) return
        val center = (left + right) / 2
        val unit = min(span / 10f, canvas.height * .049f)
        val y = canvas.height * .733f
        val box = RectF(left,y - 2.1f*unit,right,y + 2.1f*unit)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        ink.color = 0xff131333.toInt()
        canvas.drawRoundRect(box,unit*.55f,unit*.55f,ink)
        ink.textAlign = Paint.Align.CENTER
        ink.typeface = Typeface.DEFAULT_BOLD
        ink.color = if (summary.clears) 0xff8fffd7.toInt() else 0xffffd581.toInt()
        ink.textSize = unit*.64f
        canvas.drawText("${summary.label} · ${summary.covered}/${summary.stars} 格",center,y-1.06f*unit,ink)
        ink.color = 0xffffd581.toInt()
        ink.textSize = unit
        val title = if (summary.overtime) "方案 ${summary.points} 分" else "预计可得 ${summary.total} 分"
        canvas.drawText(title,center,y+.28f*unit,ink)
        ink.color = Color.WHITE
        ink.typeface = Typeface.DEFAULT
        ink.textSize = unit*.55f
        val detail = when {
            summary.overtime -> "按当前速度可能超时"
            summary.bonus != null -> "连线 ${summary.points} + 余时 ${summary.bonus}"
            summary.clears -> "余时每秒另加 1 分"
            else -> "未计时间奖励"
        }
        canvas.drawText("${summary.steps} 步 · $detail",center,y+1.44f*unit,ink)
    }

    private var grid: Grid? = null
    private var move: Move? = null
    private var paused = false
    private var positionPending = true
    private var expanded = false
    private var calibrator: View? = null
    private val bar = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = dp(23).toFloat()
            setColor(0xf0211e43.toInt())
            setStroke(dp(1),0xff9289ff.toInt())
        }
    }
    private val barParams = params(Params.WRAP_CONTENT,dp(46)).apply { x = dp(12); y = dp(70) }
    private fun button(label: String, action: () -> Unit) = TextView(ctx).apply {
        text = label
        textSize = 13f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setOnClickListener { action() }
        bar.addView(this,dp(52),dp(46))
    }
    private val ball = button("寻盘") { menu(!expanded) }
    private val toggle = button("暂停") { pause(!paused); menu(false) }
    init {
        button("诊断") {
            menu(false)
            if (paused) {
                Toast.makeText(ctx,"请先继续识别，再点诊断",Toast.LENGTH_SHORT).show()
            } else {
                // Do not paint a waiting card over the frame being diagnosed.
                awaitingDiagnostic=true
                hints.removeCallbacks(noFrame)
                hints.postDelayed(noFrame,2800)
                requestDiagnostic()
            }
        }
        button("校准") { menu(false); calibrate() }
        button("关闭",stop)
        menu(false)
        ball.setOnTouchListener(object : View.OnTouchListener {
            var sx=0f; var sy=0f; var px=0; var py=0; var drag=false
            override fun onTouch(v: View,event: MotionEvent): Boolean {
                when(event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx=event.rawX; sy=event.rawY; px=barParams.x; py=barParams.y; drag=false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx=event.rawX-sx
                        val dy=event.rawY-sy
                        if (hypot(dx,dy)>dp(5)) drag=true
                        if (drag) {
                            barParams.x=(px+dx).roundToInt().coerceIn(0,max(0,hints.width-bar.width))
                            barParams.y=(py+dy).roundToInt().coerceIn(0,max(0,hints.height-bar.height))
                            wm.updateViewLayout(bar,barParams)
                        }
                    }
                    MotionEvent.ACTION_UP -> if (!drag) v.performClick()
                }
                return true
            }
        })
    }
    fun show() {
        val p = params(Params.MATCH_PARENT,Params.MATCH_PARENT,Params.FLAG_NOT_TOUCHABLE)
        p.alpha = if (Build.VERSION.SDK_INT >= 31)
            min(.76f,ctx.getSystemService(android.hardware.input.InputManager::class.java).maximumObscuringOpacityForTouch)
            else .85f
        wm.addView(hints,p)
        tap.attach()
        wm.addView(bar,barParams)
    }
    fun resetPosition(screenWidth: Int, screenHeight: Int) {
        tap.reset()
        // Keep both the ball and its expanded actions outside the number grid.
        positionPending=true
        val landscape = screenWidth > screenHeight
        menu(false)
        barParams.x=if (landscape) max(0,screenWidth-dp(60)) else dp(12)
        barParams.y=if (landscape) screenHeight/2 else dp(70)
        wm.updateViewLayout(bar,barParams)
        endCalibration()
    }
    private fun menu(open: Boolean) {
        expanded=open
        if (open) {
            tap.reset()
            hideDiagnostic.run()
        }
        for (i in 1 until bar.childCount) bar.getChildAt(i).visibility=if(open) View.VISIBLE else View.GONE
        if (open) {
            barParams.x=min(barParams.x,max(0,hints.width-dp(262)))
            wm.updateViewLayout(bar,barParams)
        }
    }
    private fun pause(value: Boolean) {
        paused=value
        tap.reset()
        toggle.text=if (paused) "继续" else "暂停"
        render(if (paused) "已停" else "寻盘")
        onPause(value)
    }
    private val reveal = Runnable {
        // Also reveal the first move if the captured screen stops producing frames.
        val active = move ?: return@Runnable
        ball.text = "+${active.score}"
        hints.invalidate()
    }
    fun render(label: String,g: Grid? = null,m: Move? = null,summary: PlanSummary? = null, verifiedAt: Long? = null,confirmed: IntArray? = null,forecast: PlanSummary? = null) {
        progress=forecast
        if (summary != null && opening !== summary) {
            opening=summary
            previewUntil=SystemClock.uptimeMillis()+PlanSummary.PREVIEW_MS
            hints.removeCallbacks(reveal)
            hints.postDelayed(reveal,PlanSummary.PREVIEW_MS)
        }
        grid=g
        move=m
        // Relocate a control which Android clamped to the old orientation.
        if (positionPending && g != null && !expanded && hints.width > hints.height &&
            hints.width - dp(60) > g.xAt(12)+g.dx*.5f) {
            positionPending=false
            barParams.x=hints.width-dp(60)
            wm.updateViewLayout(bar,barParams)
        }
        val preview = SystemClock.uptimeMillis()<previewUntil
        if (paused || expanded || preview || diagnostic!=null || awaitingDiagnostic || label in listOf("寻盘","未匹配","等待","横屏","断帧","黑屏","结束","校准")) {
            tap.reset()
        } else {
            val target = if (g!=null && m!=null && verifiedAt!=null)
                TapGate.Target(m,g,verifiedAt) else null
            tap.refresh(target,confirmed)
        }
        ball.text=if (m!=null && SystemClock.uptimeMillis()<previewUntil) "规划" else label
        hints.invalidate()
    }
    private fun endCalibration() {
        calibrator?.let { wm.removeView(it); calibrator=null; pause(false) }
    }
    private fun calibrate() {
        pause(true)
        var first: PointF? = null
        val layer = TextView(ctx).apply {
            gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL
            text="点左上第一颗星的中心  ·  长按取消"
            setTextColor(Color.WHITE)
            setShadowLayer(6f,1f,1f,Color.BLACK)
            setBackgroundColor(0x26000000)
            textSize=16f
            setOnLongClickListener { endCalibration(); true }
            setOnTouchListener { _,e ->
                if(e.actionMasked == MotionEvent.ACTION_UP && calibrator!=null) {
                    val a=first
                    if (a==null) {
                        first=PointF(e.x,e.y)
                        text="点右下最后一颗星的中心  ·  长按取消"
                    } else {
                        val g=Grid(a.x,a.y,(e.x-a.x)/12,(e.y-a.y)/9)
                        if (g.valid(width,height) && g.dx/g.dy in .85f..1.15f) {
                            ctx.saveGrid(g,width,height)
                            endCalibration()
                        } else {
                            first=null
                            text="请重新点左上第一颗星的中心  ·  长按取消"
                        }
                    }
                }
                false
            }
        }
        calibrator=layer
        wm.addView(layer,params(Params.MATCH_PARENT,Params.MATCH_PARENT))
    }
    fun close() {
        hints.removeCallbacks(noFrame)
        hints.removeCallbacks(hideDiagnostic)
        diagnostic=null
        tap.close()
        hints.removeCallbacks(reveal)
        listOfNotNull(calibrator,bar,hints).forEach { if(it.isAttachedToWindow) wm.removeViewImmediate(it) }
    }
}
