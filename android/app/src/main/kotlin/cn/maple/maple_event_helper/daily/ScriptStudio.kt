package cn.maple.maple_event_helper.daily

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.util.TypedValue
import android.view.*
import android.widget.*
import cn.maple.maple_event_helper.HintService
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.*

/** The banner never receives game touches. A separate, visible one-shot marking
 * surface is mounted only after the user chooses "标一步" in the game. */
internal class ScriptStudio(private val service:DailyService){
    private val log=ScriptJournal(service)
    private val main=Handler(Looper.getMainLooper())
    private val worker=Executors.newSingleThreadExecutor()
    private val wm=service.getSystemService(WindowManager::class.java)
    private val density=service.resources.displayMetrics.density
    private fun dp(n:Int)=(n*density).roundToInt()
    private var banner:View?=null
    private var previewing=false
    private var mark:View?=null
    private var guide:View?=null
    private var epoch=0
    private var index=0
    private var id=DAILY
    private var data=JSONArray()
    private var arrived=false
    private var started=0L
    private var flow=BasicDaily()
    private val vision by lazy {
        service.assets.open("flutter_assets/assets/daily/basic.json").bufferedReader().use{ BasicVision(it.readText()) }
    }
    private var candidate:BasicDaily.Tap?=null
    private var busy=false
    var mode=""
        private set
    val active get()=mode.isNotEmpty()
    private val dismiss=Runnable{if(!active)hide()}
    private var trial:TouchTrial?=null
    var trialRows:List<Map<String,Any>> = emptyList()
    private fun beginTrial(){
        if(!game() || mode!="trial" || trial!=null)return
        trialRows=emptyList()
        strip("正在准备前帧 · 请稍候",false,"结束录制" to {stop("测试结束")})
        val bar=banner as? LinearLayout ?: return
        val label=bar.getChildAt(0) as TextView
        val recorder=TouchTrial(service,worker,{ x,y ->
            val xy=IntArray(2)
            bar.getLocationOnScreen(xy)
            x in xy[0] until xy[0]+bar.width && y in xy[1] until xy[1]+bar.height
        },{ label.text=it },{ stop(it) })
        trial=recorder
        recorder.start()
    }
    private val saveLabel="完成保存"
    private fun foreground()=service.rootInActiveWindow?.packageName?.toString().orEmpty()
    private fun game()=!service.getSystemService(KeyguardManager::class.java).isKeyguardLocked && foreground()==GAME
    private fun remove(view:View?){if(view!=null)runCatching{wm.removeViewImmediate(view)}}
    fun hide(){remove(banner);banner=null;previewing=false;main.removeCallbacks(dismiss)}
    fun destroy(){stop("服务已关闭");hide();worker.shutdown()}
    fun stop(reason:String="",error:Boolean=false){
        trial?.let { recorder ->
            trial=null
            recorder.close()
            trialRows=recorder.results()
            Toast.makeText(service,"$reason · ${trialRows.size} 次触摸，回脚本中心查看",Toast.LENGTH_LONG).show()
        }
        val was=active
        val source=when(mode){"trial","teach"->"demo";"basic"->"local";else->"replay"}
        epoch++;busy=false;mode=""
        main.removeCallbacksAndMessages(null)
        remove(mark);mark=null;remove(guide);guide=null;hide()
        if(was && reason.isNotEmpty()){
            log.message(reason)
            log.event(id,reason,if(error)"error" else "done",source=source)
            if(!log.overlay && reason.startsWith("已保存"))Toast.makeText(service,reason,Toast.LENGTH_SHORT).show()
        }
    }
    private fun params(full:Boolean,touch:Boolean)=WindowManager.LayoutParams(
        if(full)-1 else -2,if(full)-1 else -2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            (if(touch)0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) or
            (if(full)WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN else 0),PixelFormat.TRANSLUCENT
    ).apply{
        gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL
        y=if(full)0 else dp(4)
        if(full && Build.VERSION.SDK_INT>=30)setFitInsetsTypes(0)
        if(full && Build.VERSION.SDK_INT>=30)layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }
    fun show(module:String,text:String,level:String){
        if(active || foreground() !in setOf(GAME,service.packageName))return
        val issue=level=="error" || level=="warning"
        val prefix=when(level){"error"->"异常";"warning"->"待确认";"done"->"完成";else->"执行中"}
        strip("$prefix · ${moduleTitles[module]}  $text",issue)
        main.removeCallbacks(dismiss)
        if(!service.live)main.postDelayed(dismiss,if(issue)12000L else 5000L)
    }
    private fun actionButton(name:String,callback:()->Unit)=TextView(service).apply{
        val primary=name==saveLabel
        text=name
        gravity=Gravity.CENTER
        maxLines=1
        includeFontPadding=false
        setPadding(dp(3),0,dp(3),0)
        setTextColor(if(primary)Color.rgb(12,44,40) else Color.WHITE)
        if(primary)setTypeface(typeface,Typeface.BOLD)
        setAutoSizeTextTypeUniformWithConfiguration(9,18,1,TypedValue.COMPLEX_UNIT_DIP)
        background=GradientDrawable().apply{
            cornerRadius=dp(9).toFloat()
            setColor(Color.parseColor(if(primary)"#78EBC6" else "#353955"))
        }
        setOnClickListener{runCatching{callback()}.onFailure{stop("操作失败，请核对游戏和权限",true)}}
    }
    private fun strip(text:String,issue:Boolean=false,vararg actions:Pair<String,()->Unit>){
        hide()
        val color=Color.parseColor(if(issue)"#FFBB78" else "#74F3D3")
        val row=LinearLayout(service).apply{
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.CENTER_HORIZONTAL
            setPadding(dp(6),dp(3),dp(6),dp(5))
            background=GradientDrawable().apply{
                cornerRadius=dp(13).toFloat()
                setColor(Color.parseColor(if(issue)"#F62F1B29" else "#F6131931"));setStroke(dp(1),color)
            }
        }
        row.addView(TextView(service).apply{
            this.text=text;setTextColor(color);textSize=12f;maxLines=2
            maxWidth=dp(320)
            gravity=Gravity.CENTER
            setPadding(dp(4),dp(2),dp(4),dp(3))
        })
        val layout=params(false,actions.isNotEmpty())
        if(actions.isNotEmpty()){
            // A long message or enlarged system font must never consume the buttons' width.
            val available=if(Build.VERSION.SDK_INT>=30)wm.currentWindowMetrics.bounds.width()
                else service.resources.displayMetrics.widthPixels
            layout.width=min(dp(if(actions.size>2)320 else 238),available-dp(16))
            val buttons=LinearLayout(service).apply{orientation=LinearLayout.HORIZONTAL;isBaselineAligned=false}
            actions.forEach{(name,callback)->
                val weight=when(name){saveLabel->1.65f;"标一步"->1.25f;else->1f}
                buttons.addView(actionButton(name,callback),LinearLayout.LayoutParams(0,dp(44),weight).apply{
                    marginStart=dp(2);marginEnd=dp(2)
                })
            }
            row.addView(buttons,LinearLayout.LayoutParams(-1,-2))
        }
        runCatching{wm.addView(row,layout);banner=row}.onFailure{
            if(active)stop("无法显示示范控件",true)
            log.message("无法显示提示窗，请重新开启日常调度服务")
        }
    }
    fun previewToolbar(){
        check(!active && !service.live && foreground()==service.packageName){"请在脚本中心预览"}
        teachBar("录制栏预览 · 点任意按钮关闭",false,true)
        previewing=true
        main.postDelayed(dismiss,12000)
    }
    private fun finishTeaching(){
        if(mode!="teach" || busy || !game())return
        remove(mark);mark=null
        if(data.length()==0)controls("还未标记任何步骤",true)
        else inspect(data.getJSONObject(data.length()-1),true,true)
    }
    private fun teachBar(text:String,warning:Boolean,preview:Boolean=false){
        fun button(label:String,action:()->Unit)=label to {if(preview)hide() else action()}
        strip(text,warning,
            button("标一步"){arm()},
            button(saveLabel){finishTeaching()},
            button("撤销"){
                if(data.length()>0){
                    log.event(id,"撤销第 ${data.length()} 步","observed",source="demo",show=false)
                    data.remove(data.length()-1)
                }
                controls()
            },
            button("取消"){stop("已取消，保留原脚本")})
    }
    fun onWindow(){
        if(previewing && foreground()!=service.packageName)hide()
        if(!active && foreground() !in setOf(GAME,service.packageName))hide()
        if(active && arrived && !game())stop("已离开游戏，脚本已停止",true)
    }
    fun start(module:String,action:String){
        require((module in setOf(DAILY,GUILD) && action in setOf("teach","play","trial")) ||
            (module==DAILY && action=="basic"))
        check(Build.VERSION.SDK_INT>=34){"示范和回放需要 Android 14+"}
        check(!active && !service.live && !HintService.running){"请先停止其他任务"}
        check(!service.getSystemService(KeyguardManager::class.java).isKeyguardLocked){"请先解锁"}
        val launch=service.packageManager.getLaunchIntentForPackage(GAME)?:error("未安装枫之传说")
        val steps=if(action=="play")log.steps(module) else JSONArray()
        if(action=="play")check(steps.length()>0){"请先录制步骤"}
        hide()
        flow=BasicDaily();candidate=null
        id=module;index=0;mode=action;data=steps;arrived=false;busy=false;started=SystemClock.elapsedRealtime()
        val gen=++epoch
        log.begin(id)
        log.message("等待游戏进入前台")
        if(action=="basic")log.event(id,"准备启动日常",show=false)
        else if(action=="trial")log.event(id,"准备无标记测试",source="demo",show=false)
        else log.event(id,if(action=="teach")"开始示范" else "开始分步回放",source=if(action=="teach")"demo" else "replay",show=false)
        if(!game())try{service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}catch(e:Exception){stop("无法打开游戏",true);throw e}
        fun checkGame(){
            if(gen!=epoch)return
            if(game()){
                if(!arrived){arrived=true;started=SystemClock.elapsedRealtime();controls()}
                if(mode=="basic" && SystemClock.elapsedRealtime()-started>=30000){
                    stop(flow.stage.prompt+"超时，请核对游戏页面",true);return
                }
            }else if(arrived || SystemClock.elapsedRealtime()-started>20000){
                stop("游戏不在前台，已停止",true);return
            }
            main.postDelayed({checkGame()},550)
        }
        main.postDelayed({checkGame()},600)
    }
    private fun controls(note:String="",warning:Boolean=false){
        runCatching{render(note,warning)}.onFailure{stop("提示窗不可用，请检查权限",true)}
    }
    private fun render(note:String,warning:Boolean){
        if(!active || !game())return
        if(mode=="basic"){
            if(warning)return stop(note,true)
            strip(flow.stage.prompt,false,"停止" to {stop("已停止日常启动")})
            if(active)inspect(null,false)
            return
        }
        if(mode=="trial"){
            strip("限游戏主界面 · 临时开启触摸探索 · 最长90秒",false,
                "开始录制" to {beginTrial()},"取消" to {stop("取消测试")})
            return
        }
        if(mode=="teach"){
            teachBar(note.ifEmpty{"● ${moduleTitles[id]} · 已录 ${data.length()} 步"},warning)
        }else if(index==data.length()){
            strip(note.ifEmpty{"手势已发出，等待结果页"},warning,
                "验证结果" to {inspect(data.getJSONObject(index-1),false,true)},"停止" to {stop("未验证结果，回放已停止")})
        }else{
            val step=data.getJSONObject(index)
            drawGuide(step)
            strip(note.ifEmpty{"${index+1}/${data.length()} · ${step.optString("label","请核对标记")}"},warning,
                "确认执行" to {perform(step)},"停止" to {stop("已停止回放")})
        }
    }
    private fun drawGuide(step:JSONObject){
        remove(guide)
        val layer=object:View(service){
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(255,210,90);style=Paint.Style.STROKE;strokeWidth=dp(2).toFloat()}
            override fun onDraw(canvas:Canvas){
                val x=width*step.getInt("x")/1920f;val y=height*step.getInt("y")/864f
                canvas.drawCircle(x,y,dp(13).toFloat(),paint)
                if(step.has("x2"))canvas.drawLine(x,y,width*step.getInt("x2")/1920f,height*step.getInt("y2")/864f,paint)
            }
        }
        wm.addView(layer,params(true,false));guide=layer
    }
    private fun arm(){
        if(mark!=null || busy || !game())return
        if(data.length()>=40){controls("每个模块最多 40 步",true);return}
        hide()
        val gen=epoch
        val layer=FrameLayout(service).apply{
            setBackgroundColor(0x24132656)
            val tools=LinearLayout(service).apply{
                gravity=Gravity.CENTER_VERTICAL
                setBackgroundColor(0xe6352449.toInt());setPadding(dp(5),dp(3),dp(5),dp(3))
                addView(TextView(service).apply{
                    text="标记一次 · 8 秒后取消\n不会触发游戏"
                    textSize=12f;setTextColor(Color.WHITE);gravity=Gravity.CENTER
                    setOnClickListener{remove(mark);mark=null;controls()}
                },LinearLayout.LayoutParams(0,-2,1f))
                addView(actionButton(saveLabel){finishTeaching()},LinearLayout.LayoutParams(dp(104),dp(44)))
            }
            addView(tools,FrameLayout.LayoutParams(dp(300),-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
        fun release(){remove(layer);mark=null}
        var x=0f;var y=0f;var multi=false
        layer.setOnTouchListener{_,e->
            if(mark!==layer || gen!=epoch)return@setOnTouchListener true
            if(e.pointerCount>1)multi=true
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{x=e.rawX;y=e.rawY}
                MotionEvent.ACTION_CANCEL->{release();controls()}
                MotionEvent.ACTION_UP->{
                    val w=layer.width;val h=layer.height
                    val xx=e.rawX;val yy=e.rawY
                    release()
                    if(gen!=epoch || !game())return@setOnTouchListener true
                    if(multi || w<800 || abs(w.toDouble()/h-1920.0/864)>.04){issue("请在游戏横屏下单指操作");return@setOnTouchListener true}
                    val step=JSONObject().put("x",(x*1920/w).roundToInt()).put("y",(y*864/h).roundToInt())
                    if(hypot(xx-x,yy-y)>dp(10)){
                        step.put("x2",(xx*1920/w).roundToInt()).put("y2",(yy*864/h).roundToInt())
                            .put("duration_ms",(e.eventTime-e.downTime).coerceIn(150L,1200L))
                    }
                    inspect(step,true)
                }
            }
            true
        }
        wm.addView(layer,params(true,true));mark=layer
        main.postDelayed({if(mark===layer && epoch==gen){release();issue("标记已超时，未记录")}},8000)
    }
    private fun perform(step:JSONObject){
        if(busy || !game())return
        inspect(step,false)
    }
    private fun issue(message:String){
        busy=false
        val num=if(mode=="teach")data.length()+1 else min(index+1,data.length())
        log.event(id,"第 $num 步 · $message","error",source=if(mode=="teach")"demo" else "replay",show=false)
        controls(message,true)
    }
    @android.annotation.TargetApi(34)
    private fun inspect(input:JSONObject?,teaching:Boolean,finalFrame:Boolean=false){
        if(busy || !game())return
        val gen=epoch
        val window=service.rootInActiveWindow?.windowId?:return issue("无法读取游戏窗口")
        busy=true
        if(input!=null)strip("正在核对画面…",false,"停止" to {stop("已停止")})
        fun ok()=gen==epoch && game() && service.rootInActiveWindow?.windowId==window
        fun failure(){main.post{if(gen==epoch)issue("画面不可用，稍后重试")}}
        try{
            service.takeScreenshotOfWindow(window,worker,object:AccessibilityService.TakeScreenshotCallback{
                override fun onFailure(code:Int)=failure()
                override fun onSuccess(result:AccessibilityService.ScreenshotResult){
                    try{
                        val bitmap=result.hardwareBuffer.use{buf->
                            val hw=Bitmap.wrapHardwareBuffer(buf,result.colorSpace)!!
                            try{hw.copy(Bitmap.Config.ARGB_8888,false)!!}finally{hw.recycle()}
                        }
                        val w=bitmap.width;val h=bitmap.height
                        val layout=GameLayout(w,h)
                        val (screen,scene)=try{
                            val pack=DailyStore(service).pack()
                            if(input==null && layout.supported)vision.read(bitmap,layout,pack)
                            else Screen.read(bitmap).let{it to pack.identify(it,false).id}
                        }finally{bitmap.recycle()}
                        if(input==null){
                            main.post {
                                if(gen!=epoch)return@post
                                val bounds=wm.maximumWindowMetrics.bounds
                                if(!ok() || w!=bounds.width() || h!=bounds.height() || !layout.supported){
                                    stop("需要全屏横屏，短边至少 720 像素",true);return@post
                                }
                                runCatching { basicFrame(screen,scene,w,h) }
                                    .onFailure { stop("日常识别或点击失败",true) }
                            }
                            return
                        }
                        val step=input
                        val x=step.getInt("x");val y=step.getInt("y")
                        val local=screen.signature((x-72).coerceIn(0,1776),(y-48).coerceIn(0,768),144,96,12,8)
                        val center=screen.signature(380,120,1160,620,18,12)
                        main.post{
                            if(!ok()){
                                if(epoch==gen)stop("窗口已切换，已停止",true)
                                return@post
                            }
                            val bounds=wm.maximumWindowMetrics.bounds
                            if(w!=bounds.width() || h!=bounds.height() || abs(w.toDouble()/h-1920.0/864)>.04){
                                issue("需要全屏 20:9 横屏");return@post
                            }
                            if(scene !in setOf("home","menu","daily","completed","start_multi","start_single","progress","calendar","unknown","commission")){
                                issue("当前页面受保护");return@post
                            }
                            if(!validStep(step)){issue("标记太靠近系统边缘");return@post}
                            if(scene=="unknown" && center.toSet().size<4){
                                issue("画面特征不足，请等待加载");return@post
                            }
                            if(finalFrame){
                                if(teaching){
                                    step.put("resultScene",scene).put("resultCenter",center)
                                    log.save(id,data)
                                    stop("已保存 ${data.length()} 步示范和结果特征")
                                }else if(resultMatches(step.optString("resultScene"),scene,step.optString("resultCenter"),center)){
                                    log.event(id,"结果画面与示范一致","verified",scene,source="replay",show=false)
                                    stop("回放验证通过 · 结果画面匹配")
                                }else issue("结果页不符，未通过验证")
                            }else if(teaching){
                                step.put("scene",scene).put("local",local).put("center",center)
                                    .put("label",displayScene(scene)+" · "+if(step.has("x2"))"滑动" else "点击")
                                data.put(step);busy=false
                                log.event(id,"已标记第 ${data.length()} 步","done",scene,source="demo",details=publicStep(step),show=false)
                                controls("已标记 ${data.length()} 步，请在游戏实际操作")
                            }else if(!stepMatches(step.optString("scene"),scene,step.optString("local"),local,step.optString("center"),center)){
                                issue("画面与示范不符，未执行")
                            }else runCatching{dispatch(step,w,h)}.onFailure{issue("无法发送手势，请核对权限")}
                        }
                    }catch(_:Exception){failure()}
                }
            })
        }catch(_:Exception){failure()}
    }
    private fun basicFrame(screen:Screen,scene:String,w:Int,h:Int){
        val tap=vision.next(flow,screen,scene)
        if(tap==null || candidate!=tap){
            candidate=tap
            busy=false
            val gen=epoch
            main.postDelayed({if(gen==epoch)inspect(null,false)},450)
            return
        }
        val layout=GameLayout(w,h)
        val anchor=if(tap.next in setOf(BasicDaily.Stage.SOLO,BasicDaily.Stage.SENT))GameLayout.Anchor.CENTER else GameLayout.Anchor.LEFT
        val x=layout.x(anchor,tap.x)
        if(x !in 1 until w || layout.y(tap.y) !in 1 until h)return stop("按钮位置越界",true)
        // Dispatch and journal both use normalized 1920 x 864 coordinates.
        val step=JSONObject().put("scene",scene).put("label",tap.label)
            .put("x",(x*1920f/w).roundToInt()).put("y",tap.y)
        dispatch(step,w,h,tap)
    }
    private fun dispatch(step:JSONObject,w:Int,h:Int,tap:BasicDaily.Tap?=null){
        if(!game() || !active || service.live || HintService.running)return stop("前台或任务状态变化",true)
        val gen=epoch
        val path=Path().apply{
            moveTo(step.getInt("x")*w/1920f,step.getInt("y")*h/864f)
            if(step.has("x2"))lineTo(step.getInt("x2")*w/1920f,step.getInt("y2")*h/864f)
        }
        remove(guide);guide=null;hide()
        val startedAt=SystemClock.elapsedRealtime()
        val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,step.optLong("duration_ms",80))).build()
        val accepted=service.dispatchGesture(gesture,object:AccessibilityService.GestureResultCallback(){
            override fun onCompleted(g:GestureDescription?){
                if(gen!=epoch)return
                if(tap!=null){
                    flow.sent(tap);candidate=null;started=SystemClock.elapsedRealtime()
                    log.event(id,tap.label,"sent",step.getString("scene"),details=publicStep(step),show=false)
                    if(flow.stage==BasicDaily.Stage.SENT){
                        stop("已发送日常开始确认，请查看游戏进度");return
                    }
                    strip(tap.label+" · "+flow.stage.prompt,false,"停止" to {stop("已停止日常启动")})
                    main.postDelayed({if(gen==epoch){busy=false;controls()}},850)
                    return
                }
                index++
                log.event(id,"第 $index 步手势已发送","sent",step.getString("scene"),
                    elapsed=SystemClock.elapsedRealtime()-startedAt,source="replay",details=publicStep(step),show=false)
                main.postDelayed({if(gen==epoch){busy=false;controls()}},850)
            }
            override fun onCancelled(g:GestureDescription?){if(gen==epoch)issue("手势被中断，请核对")}
        },main)
        if(!accepted)issue("系统拒绝手势")
    }
}

internal fun validStep(s:JSONObject):Boolean{
    return insideBoard(s.optInt("x",-1),s.optInt("y",-1)) && (!s.has("x2") ||
        (insideBoard(s.optInt("x2",-1),s.optInt("y2",-1)) && s.optLong("duration_ms") in 150..1200))
}
internal fun publicStep(s:JSONObject)=JSONObject().apply{
    for(k in listOf("scene","label","x","y","x2","y2","duration_ms","resultScene"))if(s.has(k))put(k,s.opt(k))
    put("width",1920);put("height",864)
}
