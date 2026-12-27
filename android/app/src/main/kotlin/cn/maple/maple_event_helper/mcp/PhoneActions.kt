package cn.maple.maple_event_helper.mcp

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.*
import android.content.Intent
import android.graphics.*
import android.os.*
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import cn.maple.maple_event_helper.HintService
import cn.maple.maple_event_helper.daily.*
import io.flutter.plugin.common.*
import java.io.ByteArrayOutputStream
import java.util.UUID
import org.json.JSONObject
import cn.maple.maple_event_helper.mcp.CaptureWindow as Window
import java.util.concurrent.Executor
import kotlin.math.abs

internal object PhoneActions {
    private val main=Handler(Looper.getMainLooper())
    private var owner:Activity?=null
    private data class Frame(val id:String,val window:Window,val scene:Scene,val width:Int,val height:Int,val time:Long,val view:WorldView?=null)
    private var world:GameWorld?=null
    private fun world(a:Activity)=world ?: GameWorld(a.applicationContext).also{world=it}
    private var prior:Triple<Window,String,Long>?=null
    private fun priorAction(w:Window)=prior?.takeIf{
        it.first.copy(version=w.version)==w && SystemClock.elapsedRealtime()-it.third<60000
    }?.second
    private var frame:Frame?=null
    private var nextShot=0L
    fun invalidate(){frame=null}
    fun detach(a:Activity){
        if(owner!==a)return
        LinkService.bridge?.setMethodCallHandler(null)
        LinkService.bridge=null
        LinkService.close()
        owner=null
    }
    fun attach(a:Activity,messenger:BinaryMessenger,worker:Executor){
        owner?.let{detach(it)}
        owner=a
        val channel=MethodChannel(messenger,"maple/mcp")
        LinkService.bridge=channel
        channel.setMethodCallHandler{c,r->
            try{
                val ip=c.argument<String>("ip").orEmpty()
                when(c.method){
                    "info"->r.success(mapOf("ip" to wifi(a),"notify" to a.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
                        "service" to (DailyService.active!=null),"sdk" to Build.VERSION.SDK_INT))
                    "heartbeat"->{LinkService.heartbeat();r.success(null)}
                    "identity"->{
                        check(!LinkService.enabled)
                        val reset=c.argument<Boolean>("reset")==true
                        worker.execute{
                            val out=runCatching{PhoneIdentity.credentials(a,ip,reset)}
                            main.post{if(owner===a) out.fold({r.success(it)},{r.error("identity","证书生成失败，请检查 Wi-Fi 和系统时间",null)})}
                        }
                    }
                    "startPractice"->{
                        check(a.hasWindowFocus() && !locked(a) && DailyService.active!=null && Build.VERSION.SDK_INT>=34){"请保持前台并开启日常调度无障碍服务"}
                        LinkService.startPractice()
                        r.success(LinkService.session)
                    }
                    "start"->{
                        check(a.hasWindowFocus() && !locked(a)){"请在手机前台开启"}
                        LinkService.start(a,ip,c.argument<Boolean>("control")==true,c.argument<Boolean>("preview")==true)
                        r.success(LinkService.session)
                    }
                    "preview"->{
                        check(a.hasWindowFocus() && valid(a)){"请在手机 MCP 页操作"}
                        LinkService.updatePreview(c.argument<Boolean>("enabled")==true)
                        r.success(LinkService.preview)
                    }
                    "stop"->{LinkService.close();r.success(null)}
                    "copyToken"->{
                        check(valid(a) && a.hasWindowFocus())
                        val secret=a.getSharedPreferences("mcp-private",0).getString("bearer",null)!!
                        val clip=android.content.ClipData.newPlainText("MCP",secret)
                        clip.description.extras=PersistableBundle().apply{putBoolean("android.content.extra.IS_SENSITIVE",true)}
                        a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
                        r.success(null)
                    }
                    "practice"->{a.startActivity(Intent(a,PracticeActivity::class.java));r.success(null)}
                    "tool"->{
                        check((c.argument<Number>("session")?.toLong())==LinkService.session)
                        tracked(a,c.argument<String>("name")!!,c.argument<Map<String,Any>>("arguments")!!,worker,r)
                    }
                    else->r.notImplemented()
                }
            }catch(e:Exception){r.error("blocked",if(e is IllegalStateException)e.message else "操作不可用",null)}
        }
    }
    private fun locked(a:Activity)=a.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
        !a.getSystemService(PowerManager::class.java).isInteractive
    private fun valid(a:Activity)=connected(a) && !locked(a)
    private fun connected(a:Activity)=owner===a && LinkService.enabled &&
        (if(LinkService.testing) a.hasWindowFocus() || PracticeActivity.focused else wifi(a)==LinkService.address)
    private fun scope(a:Activity,node:AccessibilityNodeInfo?)=when(node?.packageName?.toString()){
        GAME->"maple"
        a.packageName->if(PracticeActivity.visible)"practice" else "private"
        else->"other"
    }
    private fun window(a:Activity,s:DailyService):Window? {
        if(!valid(a)||DailyService.active!==s || Build.VERSION.SDK_INT<34 || HintService.running || s.live || s.studio.active)return null
        val node=s.rootInActiveWindow?:return null
        val app=scope(a,node)
        if(LinkService.testing && (app!="practice" || !PracticeActivity.focused))return null
        if(app!="maple" && app!="practice")return null
        val bounds=s.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        return Window(LinkService.session,s.windowVersion,node.windowId,app,bounds.width(),bounds.height(),LinkService.captureEpoch)
    }
    private val titles=mapOf("get_game_scene" to "识别游戏场景","click_button" to "按标识点击","open_app" to "打开应用","screenshot" to "观察画面","get_ui_tree" to "读取页面",
        "tap" to "点击","swipe" to "滑动","back" to "返回","home" to "回到桌面",
        "run_skill" to "启动日常","pause_skill" to "暂停日常","stop_skill" to "停止日常")
    private fun tracked(a:Activity,name:String,args:Map<String,Any>,worker:Executor,r:MethodChannel.Result){
        val title=titles[name]?.let{if(name=="click_button")it+" "+args["button_id"] else it}
        if(title==null || !valid(a) || LinkService.testing)return execute(a,name,args,worker,r)
        val log=ScriptJournal(a)
        val where=scope(a,DailyService.active?.rootInActiveWindow)
        val id=when{
            name.endsWith("_skill")->DAILY
            args["app"]=="practice" || where=="practice"->"practice"
            where=="maple" || args["app"]=="maple"->log.module
            else->"hermes"
        }
        val before=frame
        val start=SystemClock.elapsedRealtime()
        val gesture=if(name in setOf("tap","swipe") && before!=null && before.id==args["frame_id"]){
            JSONObject().put("width",before.width).put("height",before.height).apply{
                for(k in listOf("x","y","x1","y1","x2","y2","duration_ms"))(args[k] as? Int)?.let{put(k,it)}
            }
        }else null
        val visible=id!="practice" && !name.endsWith("_skill")
        // Adding an accessibility overlay emits a window transition on Redmi.
        // Do not change the window between observing a frame and using it.
        log.event(id,"Hermes · $title",source="hermes",show=false)
        fun finish(note:String,level:String,scene:String=""){
            log.event(id,"$title · $note",level,scene,elapsed=SystemClock.elapsedRealtime()-start,
                source="hermes",details=gesture,show=visible && !isObservation(name) &&
                    DailyService.active?.live!=true)
        }
        val tracked=object:MethodChannel.Result{
            override fun success(result:Any?){
                val reply=result as? Map<*,*>
                val scene=reply?.get("scene") as? String ?: if(gesture!=null)before?.scene?.id.orEmpty() else ""
                when(reply?.get("performed")){
                    false->finish("手势未执行","error",scene)
                    true->finish("手势已发送","sent",scene)
                    else->finish(if(scene.isEmpty())"已响应" else displayScene(scene),"observed",scene)
                }
                r.success(result)
            }
            override fun error(errorCode:String,errorMessage:String?,errorDetails:Any?){
                val reason=when{
                    errorCode=="changed" || errorMessage=="Refresh screenshot"->"画面已变化，请重新截图"
                    errorCode=="protected"->"无法识别或截图"
                    errorMessage?.startsWith("[LOCAL_BUSY]")==true->"本机任务正在执行"
                    errorMessage=="Read only"->"当前只读"
                    else->"操作受限，请核对页面和权限"
                }
                finish(reason,"error")
                r.error(errorCode,errorMessage,errorDetails)
            }
            override fun notImplemented()=r.notImplemented()
        }
        try{execute(a,name,args,worker,tracked)}
        catch(e:Exception){tracked.error("blocked",if(e is IllegalStateException)e.message else "操作不可用",null)}
    }
    private fun execute(a:Activity,name:String,args:Map<String,Any>,worker:Executor,r:MethodChannel.Result){
        check(connected(a)){"[DISCONNECTED] 会话已结束，请在手机重新开启 MCP，再调用 reconnect"}
        if(locked(a)){
            invalidate()
            if(name=="device_status" && !LinkService.testing){
                r.success(mapOf("foreground" to "locked","locked" to true,"control" to false,
                    "accessibility" to (DailyService.active!=null),"background_launch" to false))
                return
            }
            error("[LOCAL_BUSY] 手机处于锁屏或息屏状态，请解锁后重新观察")
        }
        val s=DailyService.active
        val store=DailyStore(a)
        val foreground=scope(a,s?.rootInActiveWindow)
        if(LinkService.testing){
            check(name in setOf("device_status","get_ui_tree","screenshot","tap","swipe","back") ||
                (name=="open_app" && args["app"]=="practice" && a.hasWindowFocus())){"Practice only"}
        }
        if(name=="get_world_model"){
            r.success(mapOf("model" to world(a).catalogue()));return
        }
        if(name=="get_execution_history"){
            r.success(mapOf("report" to ScriptJournal(a).historyReport(args["module"] as String)))
            return
        }
        if(name=="device_status"){
            r.success(mapOf("foreground" to foreground,"accessibility" to (s!=null),
                "studio_mode" to s?.studio?.mode,"recording" to ScriptJournal(a).recording,
                "module" to ScriptJournal(a).module,
                "locked" to false,"helper_foreground" to a.hasWindowFocus(),
                "background_launch" to (s!=null && LinkService.control && !LinkService.testing &&
                    !s.studio.active && !HintService.running && store.status!="running"),
                "helper_version" to "1.7.7","unknown_preview" to LinkService.preview,"window_capture" to (Build.VERSION.SDK_INT>=34),"control" to LinkService.control,
                "seconds_left" to (if(LinkService.testing) LinkService.remaining()/1000 else null),
                "unlimited" to !LinkService.testing,"daily" to store.status,"star" to HintService.running))
            return
        }
        check(s?.studio?.active!=true){"[LOCAL_BUSY] 手机正在示范或回放，请先在本机停止"}
        val observe=isObservation(name)
        if(!observe && name!="click_button")prior=null
        check(observe || LinkService.control){"Read only"}
        if(name=="pause_skill" || name=="stop_skill"){
            invalidate()
            store.command(if(name=="pause_skill")"pause" else "stop")
            r.success(mapOf("daily" to store.status));return
        }
        check(!HintService.running && store.status!="running"){"Local runner in control"}
        if(name=="open_app"){
            val background=!a.hasWindowFocus()
            if(background)check(s!=null){"[LOCAL_BUSY] 后台打开游戏需要启用日常调度无障碍服务"}
            val app=args["app"]
            if(app=="maple" && foreground=="maple"){
                invalidate()
                r.success(mapOf("requested" to app,"foreground" to true))
                return
            }
            invalidate()
            val intent=when(args["app"]){
                "practice"->Intent(a,PracticeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                "maple"->a.packageManager.getLaunchIntentForPackage(GAME)?:error("Maple not installed")
                else->error("App not allowed")
            }
            if(background){
                check(!LinkService.testing && s!=null && s===DailyService.active && valid(a))
                s.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }else a.startActivity(intent)
            if(LinkService.testing){
                r.success(mapOf("requested" to app))
                return
            }
            val session=LinkService.session
            fun verify(left:Int){
                if(!valid(a) || session!=LinkService.session){
                    r.error("changed","[WINDOW_CHANGED] 启动后会话状态已变化，请重新检查设备",null)
                    return
                }
                val inFront=scope(a,DailyService.active?.rootInActiveWindow)==app
                if(!inFront && left>0){
                    main.postDelayed({verify(left-1)},250)
                }else{
                    val result=mutableMapOf<String,Any>("requested" to app!!,"foreground" to inFront)
                    if(!inFront)result["next"]="尚未确认进入前台，请先查 device_status，检查系统后台弹出界面权限，勿重复启动"
                    r.success(result)
                }
            }
            verify(12)
            return
        }
        check(s!=null){"Enable daily accessibility service on phone"}
        if(name=="run_skill"){
            check(args["skill"]=="daily" && store.status=="idle" && (foreground=="maple" || a.hasWindowFocus() || !LinkService.testing && foreground!="private")){"Check daily runner on phone"}
            invalidate();store.command("start")
            r.success(mapOf("daily" to store.status));return
        }
        check(Build.VERSION.SDK_INT>=34){"[ANDROID_VERSION] 截图需要 Android 14 或以上"}
        check(!s.live){"[LOCAL_BUSY] 本机脚本正在操作，请先暂停"}
        check(s.rootInActiveWindow!=null){"[NO_WINDOW] 已连接，当前无可读取的前台窗口，稍后重试"}
        check(foreground!="private"){"[WINDOW_BLOCKED] 已连接，当前是助手设置页。请先打开练习页或游戏"}
        check(foreground=="practice" || foreground=="maple"){"[WINDOW_BLOCKED] 已连接，当前应用不在允许范围内。请返回练习页或游戏"}
        val w=window(a,s)?:error("[WINDOW_CHANGED] 窗口已切换，请重新观察")
        val semantic=name=="get_game_scene" || name=="click_button"
        if(semantic)check(w.app=="maple"){"[WINDOW_BLOCKED] 请先打开游戏"}
        val old=frame
        if(!observe){
            invalidate()
            check(old!=null && (old.view!=null)==semantic && args["frame_id"]==old.id && old.window==w && SystemClock.elapsedRealtime()-old.time<60000){"Refresh screenshot"}
        }
        if(name=="screenshot" || name=="get_game_scene")invalidate()
        observeAndDispatch(a,s,name,args,worker,r,w,old,0)
    }
    private fun observeAndDispatch(a:Activity,s:DailyService,name:String,args:Map<String,Any>,
                                   worker:Executor,r:MethodChannel.Result,w:Window,old:Frame?,attempt:Int){
        fun stable():Boolean {
            val current=window(a,s)
            if(current==w)return true
            if(current!=null && w.canRecapture(name,current,attempt)){
                observeAndDispatch(a,s,name,args,worker,r,current,null,attempt+1)
            }else{
                r.error("changed","[WINDOW_CHANGED] 窗口已变化，本次未执行。等画面稳定后重新截图。",null)
            }
            return false
        }
        val delay=maxOf(if(attempt==0)0L else 250L,nextShot-SystemClock.elapsedRealtime())
        main.postDelayed({
            if(!stable())return@postDelayed
            nextShot=SystemClock.elapsedRealtime()+650
            capture(a,s,w,worker,r,name){bitmap,scene,view->
                if(view!=null){
                    main.post reply@{
                        if(!stable())return@reply
                        val model=world(a)
                        val priorId=priorAction(w)
                        if(name=="get_game_scene"){
                            val info=model.describe(view,w.w,w.h,priorId,LinkService.control).toMutableMap()
                            if(info["actionable"]==true){
                                val f=Frame(UUID.randomUUID().toString(),w,scene,w.w,w.h,SystemClock.elapsedRealtime(),view)
                                frame=f;info["frame_id"]=f.id
                            }
                            if(view.page in setOf("protected","unsupported","completed"))prior=null
                            r.success(info)
                        }else{
                            val id=args["button_id"] as String
                            val point=model.point(view,id,w.w,w.h,priorId)
                            if(!LinkService.control || old==null || old.view!=view || point==null ||
                                SystemClock.elapsedRealtime()-old.time>30000){
                                r.error("blocked","[STALE_OR_BLOCKED] 请重新调用 get_game_scene 核对可用按钮",null)
                                return@reply
                            }
                            prior=null
                            val target=Scene(view.page,cn.maple.maple_event_helper.daily.Point((point.x*1920.0/w.w).toInt(),(point.y*864.0/w.h).toInt()))
                            runCatching {
                                gesture(s,"tap",mapOf("x" to point.x,"y" to point.y),old.copy(scene=target),r){ok->
                                    if(ok)prior=Triple(w,id,SystemClock.elapsedRealtime())
                                }
                            }.onFailure{r.error("blocked","[BUTTON_BLOCKED] 位置校验未通过",null)}
                        }
                    }
                    return@capture
                }
                when(name){
                    "screenshot"->{
                        val preview=w.app=="maple" && scene.id !in safeScenes
                        val f=if(preview)null else Frame(UUID.randomUUID().toString(),w,scene,bitmap.width,bitmap.height,SystemClock.elapsedRealtime())
                        val data=ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.PNG,100,data)
                        val png=data.toByteArray()
                        val response=mutableMapOf<String,Any>("png" to png,"width" to bitmap.width,"height" to bitmap.height,
                            "scene" to scene.id,"preview_only" to preview)
                        if(f!=null){
                            response["frame_id"]=f.id
                            scene.tap?.let{response["target_x"]=it.x*f.width/1920;response["target_y"]=it.y*f.height/864}
                        }else response["next"]="仅供观察，不可操作。等待加载或请用户手动处理后重新截图。"
                        main.post{if(stable()){frame=f;r.success(response)}}
                    }
                    else->main.post{
                        try{
                            if(!stable())return@post
                            if(name=="get_ui_tree"){
                                val labels=mutableListOf<String>()
                                if(w.app=="practice")labels(s.rootInActiveWindow,labels,0)
                                val info=mutableMapOf<String,Any>("scene" to scene.id,"labels" to labels)
                                if(w.app=="maple" && scene.id !in safeScenes){
                                    invalidate()
                                    info["preview_only"]=true
                                }
                                if(w.app=="practice")info.putAll(PracticeActivity.targets(w.w,w.h))
                                r.success(info)
                            }else{
                                check(LinkService.control && old!=null && old.scene==scene)
                                gesture(s,name,args,old,r)
                            }
                        }catch(_:Exception){r.error("blocked","Action outside current scene. Observe again.",null)}
                    }
                }
            }
        },delay)
    }
    private fun labels(n:AccessibilityNodeInfo?,out:MutableList<String>,depth:Int){
        if(n==null || depth>8 || out.size>=24)return
        // The service listens to window transitions. A changed TextView can
        // still have the previous value in AccessibilityNodeInfo's cache.
        if(!n.refresh() || n.isPassword || n.isEditable)return
        if(n.isVisibleToUser)n.text?.let{out.add(it.take(80).toString())}
        for(i in 0 until minOf(n.childCount,16))labels(n.getChild(i),out,depth+1)
    }
    @android.annotation.TargetApi(34)
    private fun capture(a:Activity,s:DailyService,w:Window,worker:Executor,r:MethodChannel.Result,name:String,consume:(Bitmap,Scene,WorldView?)->Unit){
        fun fail(message:String="[CAPTURE_FAILED] 手机已连接，但窗口暂时无法截图"){main.post{r.error("protected",message,null)}}
        try{
            s.takeScreenshotOfWindow(w.id,worker,object:AccessibilityService.TakeScreenshotCallback{
                override fun onFailure(code:Int)=fail("[CAPTURE_FAILED] 手机已连接，系统拒绝截图，错误码 $code")
                override fun onSuccess(result:AccessibilityService.ScreenshotResult){
                    try{
                        val raw=result.hardwareBuffer.use{buffer->
                            val hw=Bitmap.wrapHardwareBuffer(buffer,result.colorSpace)!!
                            try{hw.copy(Bitmap.Config.ARGB_8888,true)!!}finally{hw.recycle()}
                        }
                        try{
                            if(raw.width!=w.w || raw.height!=w.h)return fail("[WINDOW_SIZE] 请退出分屏或小窗后重试")
                            if(name=="get_game_scene" || name=="click_button"){
                                val view=world(a).observe(raw,DailyStore(a).pack())
                                consume(raw,Scene(view.page),view)
                                return
                            }
                            val scene=if(w.app=="practice")Scene("practice") else{
                                if(w.w.toDouble()/w.h !in 2.18..2.26)return fail("[SCREEN_RATIO] 当前识别包需要横屏 20:9")
                                val detected=DailyStore(a).pack().identify(Screen.read(raw),false)
                                when(sceneAccess(detected.id,name,LinkService.preview)){
                                    SceneAccess.PRIVATE->return fail("[SCENE_BLOCKED] PRIVATE_SCENE · 助手限制此页面的远程查看，请在手机手动处理")
                                    SceneAccess.DISABLED->return fail("[SCENE_BLOCKED] PREVIEW_DISABLED · 已截取游戏窗口，助手未开启预览。请在手机 MCP 页开启「未识别画面只读预览」，无需断开")
                                    SceneAccess.NO_ACTION->return fail("[SCENE_BLOCKED] VIEW_ONLY · 画面仅供观察，请在手机手动处理")
                                    else->Unit
                                }
                                val mask=Paint().apply{color=Color.BLACK}
                                Canvas(raw).apply{
                                    drawRect(0f,0f,w.w*.355f,w.h*.255f,mask)
                                    drawRect(0f,w.h*.91f,w.w*.42f,w.h.toFloat(),mask)
                                }
                                detected
                            }
                            val scale=minOf(1f,1280f/maxOf(w.w,w.h))
                            val small=Bitmap.createScaledBitmap(raw,(w.w*scale).toInt(),(w.h*scale).toInt(),true)
                            try{consume(small,scene,null)}finally{if(small!==raw)small.recycle()}
                        }finally{raw.recycle()}
                    }catch(_:Exception){fail()}
                }
            })
        }catch(_:Exception){fail()}
    }
    private fun gesture(s:DailyService,name:String,args:Map<String,Any>,f:Frame,r:MethodChannel.Result,after:(Boolean)->Unit={}){
        fun done(ok:Boolean){after(ok);r.success(mapOf("performed" to ok,"observe_again" to true))}
        if(name=="back"||name=="home"){
            done(s.performGlobalAction(if(name=="back")AccessibilityService.GLOBAL_ACTION_BACK else AccessibilityService.GLOBAL_ACTION_HOME));return
        }
        val path=Path()
        fun point(key:String,move:Boolean){
            val x=args["x$key"] as Int;val y=args["y$key"] as Int
            require(x in 0 until f.width && y in 0 until f.height)
            if(f.window.app=="maple"){
                val target=f.scene.tap?:error("No action")
                require(name=="tap" && abs(x-target.x*f.width/1920)<=6 && abs(y-target.y*f.height/864)<=6)
            }
            val px=(x+.5f)*f.window.w/f.width;val py=(y+.5f)*f.window.h/f.height
            require(px>f.window.w*.02 && px<f.window.w*.98 && py>f.window.h*.045 && py<f.window.h*.95)
            if(move)path.moveTo(px,py) else path.lineTo(px,py)
        }
        val duration=when(name){
            "tap"->{point("",true);85L}
            "swipe"->{point("1",true);point("2",false);(args["duration_ms"] as Int).toLong().also{require(it in 150..1200)}}
            else->error("Unsupported")
        }
        val g=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,duration)).build()
        if(!s.dispatchGesture(g,object:AccessibilityService.GestureResultCallback(){
            override fun onCompleted(gestureDescription:GestureDescription)=done(true)
            override fun onCancelled(gestureDescription:GestureDescription)=done(false)
        },main))done(false)
    }
}
