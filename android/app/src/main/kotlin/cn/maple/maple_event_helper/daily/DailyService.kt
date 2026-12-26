package cn.maple.maple_event_helper.daily

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.*
import android.graphics.*
import android.os.*
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs

class DailyService:AccessibilityService(){
    companion object {
        @Volatile var active:DailyService?=null
            private set
    }
    private val store by lazy { DailyStore(this) }
    internal val studio by lazy { ScriptStudio(this) }
    private val journal by lazy { ScriptJournal(this) }
    private val p get()=store.p
    private val handler=Handler(Looper.getMainLooper())
    private val reader=Executors.newSingleThreadExecutor()
    private var token=0L
    var live=false
        private set
    private lateinit var pack:Pack
    private var watch=Watch()
    private var previous=""
    private var lastTap=""
    private var lastTapAt=0L
    private var selected=-1
    private var currentAvatar=""
    private var startedAt=0L
    private var previousScope=""
    private var windowGeneration=0L
    val windowVersion get()=windowGeneration
    private val receiver=object:BroadcastReceiver(){
        override fun onReceive(ctx:Context,intent:Intent) {
            if(intent.action==Intent.ACTION_USER_PRESENT) store.command("unlock")
            else {
                studio.stop("息屏，已停止示范或回放",true)
                if(live) {cancel();store.update("locked","等待解锁后补跑")}
            }
        }
    }

    override fun onServiceConnected(){
        super.onServiceConnected()
        active=this
        val filter=IntentFilter(Intent.ACTION_USER_PRESENT).apply{ addAction(Intent.ACTION_SCREEN_OFF) }
        if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,filter,RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver,filter)
        if(store.status=="running") store.update("paused","服务已重连，请核对进度后继续")
        if(store.status=="locked" && !locked()) store.command("unlock")
    }
    override fun onAccessibilityEvent(event:AccessibilityEvent?){
        if(event?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
            windowGeneration++
            studio.onWindow()
        }
    }
    override fun onInterrupt(){
        if(live) pause("系统中断了无障碍服务")
        if(studio.active)studio.stop("无障碍服务中断",true)
    }
    override fun onDestroy(){
        if(live) pause("无障碍服务断开")
        studio.destroy()
        if(active===this)active=null
        runCatching{unregisterReceiver(receiver)}
        reader.shutdown()
        super.onDestroy()
    }
    private fun locked()=getSystemService(KeyguardManager::class.java).isKeyguardLocked
    private fun foreground():String {
        val root=rootInActiveWindow ?: return ""
        return root.packageName?.toString().orEmpty()
    }
    fun cancel(){
        live=false;token++
        handler.removeCallbacksAndMessages(null)
    }
    private fun pause(why:String){
        cancel()
        store.update("paused",why)
    }
    fun begin(){
        cancel()
        journal.begin(DAILY)
        try{
            pack=store.pack()
            watch=Watch();previous="";previousScope="";lastTap="";selected=-1;currentAvatar=""
            startedAt=SystemClock.elapsedRealtime()
            live=true
            store.update("running","正在核对游戏画面")
            if(foreground() !in setOf(GAME,QQ)){
                val launch=packageManager.getLaunchIntentForPackage(GAME) ?: error("未安装游戏")
                startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            later(1200)
        } catch(e:Exception){pause("无法启动，请检查游戏与技能包")}
    }
    private fun later(ms:Long=700){
        val epoch=token
        handler.postDelayed({ if(live && epoch==token) runCatching { tick(epoch) }.onFailure { pause("画面检查失败，请核对权限") } },ms)
    }

    @android.annotation.TargetApi(30)
    private fun tick(epoch:Long){
        if(p.getString("date","")!=today()){cancel();store.update("idle","已跨日，等待下一次调度");return}
        if(locked()){cancel();store.update("locked","等待解锁后补跑");return}
        val pkg=foreground()
        if(pkg !in setOf(GAME,QQ)){
            previous=""
            if(SystemClock.elapsedRealtime()-startedAt>10000) pause("游戏不在前台，请回到游戏后继续") else later()
            return
        }
        if(pkg==QQ && store.phase!=Phase.ENTER){pause("未预期的 QQ 页面");return}
        if(previousScope!=pkg){previousScope=pkg;previous=""}
        val window=windowGeneration
        val callback=object:TakeScreenshotCallback{
            override fun onFailure(code:Int) {
                handler.post { if(epoch==token && live) pause("系统拒绝截图，请核对屏幕权限") }
            }
            override fun onSuccess(result:ScreenshotResult){
                val source=result.hardwareBuffer
                val value=runCatching {
                    val hw=Bitmap.wrapHardwareBuffer(source,result.colorSpace) ?: error("无数据")
                    val bitmap=try{hw.copy(Bitmap.Config.ARGB_8888,false)}finally{hw.recycle()}
                    try {
                        val w=bitmap.width;val h=bitmap.height
                        val full=if(Build.VERSION.SDK_INT>=34 && pkg==GAME){
                            val bounds=getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
                            w==bounds.width() && h==bounds.height()
                        }else true
                        if(!full || w<800 || abs(w.toDouble()/h-1920.0/864)>.04) null else {
                            val screen=Screen.read(bitmap)
                            Triple(screen,pack.identify(screen,pkg==QQ),Point(w,h))
                        }
                    } finally { bitmap.recycle() }
                }
                source.close()
                handler.post{
                    if(epoch!=token || !live)return@post
                    if(window!=windowGeneration || locked() || foreground()!=pkg){previous="";later();return@post}
                    runCatching{
                        val frame=value.getOrThrow()
                        if(frame==null) unknown(null)
                        else evaluate(frame.first,frame.second,frame.third)
                    }.onFailure{pause("场景校验失败，已停止操作")}
                }
            }
        }
        if(Build.VERSION.SDK_INT>=34 && pkg==GAME){
            val target=rootInActiveWindow?.windowId ?: return later()
            takeScreenshotOfWindow(target,reader,callback)
        }else{
            studio.hide()
            takeScreenshot(Display.DEFAULT_DISPLAY,reader,callback)
        }
    }
    private fun unknown(screen:Screen?){
        store.update("running","未识别当前画面，等待恢复",false)
        if(!watch.expired(true,SystemClock.elapsedRealtime())){later();return}
        // Persist only a sanitized game panel. Never store QQ, authorization pages or raw frames.
        val saved=screen!=null && foreground()==GAME && store.phase==Phase.RUNNING && runCatching {
            val file=File(store.logs,"scene-${System.currentTimeMillis()}.png")
            val out=Bitmap.createBitmap(960,432,Bitmap.Config.ARGB_8888)
            out.eraseColor(Color.rgb(22,23,40))
            // Keep coarse colour structure only, excluding account, chat, character, and status areas.
            val canvas=Canvas(out)
            val paint=Paint()
            for(y in 92 until 344 step 12) for(x in 320 until 644 step 12) {
                paint.color=screen.pixels[y*960+x]
                canvas.drawRect(x.toFloat(),y.toFloat(),x+12f,y+12f,paint)
            }
            file.outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
            out.recycle()
            store.logs.listFiles()?.filter{it.name.endsWith(".png")}?.sortedByDescending{it.name}?.drop(12)?.forEach{it.delete()}
            true
        }.getOrDefault(false)
        pause(if(saved)"未知画面持续 30 秒，已保存脱敏截图" else "未知画面持续 30 秒，已记录步骤，未留敏感画面")
    }

    private fun evaluate(screen:Screen,s:Scene,size:Point){
        val now=SystemClock.elapsedRealtime()
        val phase=store.phase
        val a=store.account
        val choice=if(phase==Phase.NEXT && store.mask==7 && s.id=="privacy") Action("desktop",phase)
            else decide(phase,s.id,a in 0..2,store.mask==7)
        val key="${s.id}/${s.dx}/${s.dy}"
        if(choice.kind=="pause"){pause(choice.reason);return}
        if(choice.kind=="unknown"){previous="";unknown(screen);return}
        watch.expired(false,now)
        if(choice.kind=="hold"){
            previous="";store.update("running",choice.reason,false);later(1600);return
        }
        if(previous!=key){
            previous=key
            if(lastTap.isNotEmpty() && lastTap!=key){
                journal.event(DAILY,"已切换到${displayScene(s.id)}","observed",s.id,elapsed=now-lastTapAt)
                lastTap=""
            }
            later(480);return
        }
        if(lastTap==key){
            if(now-lastTapAt>6500) pause("操作后画面未改变 · ${s.id}") else later()
            return
        }
        previous=""
        var point=s.tap
        var next=choice.next
        when(choice.kind){
            "desktop" -> {
                if(!performGlobalAction(GLOBAL_ACTION_HOME)){pause("返回桌面失败");return}
                val epoch=token
                handler.postDelayed({
                    if(token!=epoch || !live)return@postDelayed
                    val home=packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),0)
                        ?.activityInfo?.packageName
                    if(foreground()!=home){pause("请确认已回到手机桌面");return@postDelayed}
                    cancel()
                    p.edit().putString("phase","ENTER").putInt("account",-1).apply()
                    store.update("idle","三个账号的日常已全部完成")
                },1500)
                return
            }
            "menu" -> point=Point(1792,46)
            "role" -> {
                val role=screen.signature(563,252,276,56,69,14)
                if(role.toSet().size<3){pause("无法核对角色编号");return}
                val bound=(0..2).filter{i->p.getStringSet("roles$i",emptySet())!!.any{distance(it,role)<0.56}}
                val id=when{
                    bound.size>1 || (bound.size==1 && a>=0 && a!=bound.single())-> -1
                    bound.size==1 -> bound.single()
                    a>=0 && selected==a -> a
                    else -> -1
                }
                if(id<0){
                    p.edit().putString("pendingRole",role).apply()
                    pause("角色归属不明确，请打开日常调度绑定账号");return
                }
                bindRole(store,id,role)
                if(store.mask and (1 shl id)!=0){
                    next=Phase.LEAVING // already in settings, use the verified red exit button
                }else{
                    point=Point(1684,48)
                    next=Phase.OPEN
                }
            }
            "complete" -> p.edit().putInt("mask",store.mask or (1 shl a)).apply()
            "account" -> {
                point=handleAccount(screen,s) ?: return
            }
        }
        if(point==null){pause("当前步骤缺少点击目标");return}
        val dest=Point(point.x+s.dx,point.y+s.dy)
        if(dest.x !in 1..1919 || dest.y !in 1..863){pause("目标超出屏幕");return}
        if(locked() || foreground()!=previousScope){pause("前台已切换");return}
        val path=Path().apply{moveTo(dest.x*size.x/1920f,dest.y*size.y/864f)}
        val epoch=token
        val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,75)).build()
        val title=when(choice.kind){
            "menu"->"打开右上角菜单"
            "role"->"核对角色归属"
            "complete"->"确认日常完成"
            "account"->"选择已确认的账号"
            else->when(s.id){
                "home"->"打开日常助手"
                "daily"->"启动日常任务"
                "menu"->"进入环境设置"
                "start_multi","start_single"->"确认开始"
                "settings","exit_confirm"->"退出当前角色"
                else->"点击 · ${displayScene(s.id)}"
            }
        }
        journal.event(DAILY,title,"running",s.id,dest)
        lastTap=key;lastTapAt=now
        val result=dispatchGesture(gesture,object:GestureResultCallback(){
            override fun onCompleted(g:GestureDescription?){
                if(epoch!=token || !live)return
                if(next==Phase.NEXT) {
                    selected=-1;currentAvatar=""
                    p.edit().putInt("account",-1).apply()
                }
                p.edit().putString("phase",next.name).apply()
                store.record("已点按 ${s.id}，等待下一屏")
                journal.event(DAILY,"$title · 等待画面变化","sent",s.id,dest,SystemClock.elapsedRealtime()-now)
                later(950)
            }
            override fun onCancelled(g:GestureDescription?){
                if(epoch==token && live)pause("操作被中断，请核对画面")
            }
        },handler)
        if(!result)pause("系统未接受手势")
    }

    private fun handleAccount(screen:Screen,s:Scene):Point?{
        val x=s.dx;val y=s.dy
        if(s.id=="qq_card"){
            val avatar=screen.signature(121+x,466+y,52,52,8,8)
            if(selected<0){currentAvatar=avatar;return s.tap}
            if(distance(avatar,currentAvatar)>1.6 || !p.getBoolean("approved",false)){
                pause("需核对 QQ 账号与登录授权");return null
            }
            p.edit().putInt("account",selected).apply()
            return Point(326,604)
        }
        val avatars=(0..2).map{screen.signature(119+x,551+y+76*it,40,40,8,8)}
        val ids=(0..2).map{screen.signature(176+x,575+y+76*it,112,24,28,6)}
        if(ids.any{it.toSet().size<2} || avatars.any{it.toSet().size<3}){
            pause("无法确认三个 QQ 账号");return null
        }
        val signatures=avatars.zip(ids){v,n->v+v+n}
        val saved=(0..2).map {p.getString("identity$it",null)}
        val refs=if(saved.all{it==null}) signatures else saved.filterNotNull()
        val rows=signatures.map{findMatch(it,refs,0.76,0.29)}
        if(rows.filterNotNull().toSet().size!=3){pause("账号列表发生变化，请人工确认");return null}
        val default=findMatch(currentAvatar,avatars,1.6,0.45)
        if(default==null){pause("无法确认 QQ 默认账号");return null}
        if(saved.all{it==null}){
            val editor=p.edit()
            signatures.forEachIndexed{i,v->editor.putString("identity$i",v)}
            editor.apply()
        }
        val row=(listOf(default)+listOf(0,1,2)).firstOrNull{store.mask and (1 shl rows[it]!!)==0}
        if(row==null){pause("没有可用账号");return null}
        selected=rows[row]!!
        currentAvatar=avatars[row]
        return Point(232,570+76*row)
    }
}

internal fun bindRole(store:DailyStore,id:Int,role:String) {
    require(id in 0..2)
    val p=store.p
    val editor=p.edit()
    for(i in 0..2){
        val roles=p.getStringSet("roles$i",emptySet())!!.filter{distance(it,role)>=0.56}.toMutableSet()
        if(i==id)roles.add(role)
        editor.putStringSet("roles$i",roles)
    }
    editor.putInt("account",id).remove("pendingRole").apply()
}
