package cn.maple.maple_event_helper.daily

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.TouchInteractionController
import android.app.KeyguardManager
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityManager
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executor

// One explicitly started, foreground-only experiment. No gesture injection.
@android.annotation.TargetApi(34)
internal class TouchTrial(
    private val service: DailyService,
    private val worker: Executor,
    private val ignore: (Int,Int)->Boolean,
    private val status: (String)->Unit,
    private val finish: (String)->Unit
) : TouchInteractionController.Callback {
    private val handler = Handler(Looper.getMainLooper())
    private val controller = service.getTouchInteractionController(Display.DEFAULT_DISPLAY)
    private val wm = service.getSystemService(WindowManager::class.java)
    private val bounds = wm.maximumWindowMetrics.bounds
    private val rotation = wm.defaultDisplay.rotation
    private val window = service.rootInActiveWindow?.windowId
    private val flag = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
    private var registered = false
    private var requested = false
    @Volatile private var running = false
    private data class Shot(val time:Long, val jpeg:ByteArray)
    private var latest:Shot? = null
    private var count = 0
    private var failures = 0
    private var lastDown = 0L
    private var pending:MutableMap<String,Any>? = null
    private val samples = mutableListOf<Map<String,Any>>()
    fun results() = samples.toList()

    private fun valid():Boolean {
        if(!running || window==null || service.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        val root = service.rootInActiveWindow ?: return false
        return root.windowId==window && root.packageName?.toString()==GAME &&
            wm.defaultDisplay.rotation==rotation && wm.maximumWindowMetrics.bounds==bounds
    }
    fun start(){
        val info = service.serviceInfo
        if(service.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled ||
            info.flags and flag != 0) return finish("已有触摸探索服务，未启用录制")
        if(info.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_TOUCH_EXPLORATION == 0)
            return finish("服务缺少触摸探索权限，请重新开启日常调度服务")
        running=true
        if(!valid() || bounds.width()<=bounds.height()) return finish("请在横屏游戏内开始")
        handler.postDelayed({ if(running) finish("90 秒测试结束") },90000)
        capture()
    }

    fun close(){
        running=false
        handler.removeCallbacksAndMessages(null)
        if(requested) {
            val info=service.serviceInfo
            info.flags=info.flags and flag.inv()
            service.serviceInfo=info
            requested=false
        }
        if(registered) runCatching { controller.unregisterCallback(this) }
        registered=false
        latest=null
        pending=null
    }

    override fun onStateChanged(state:Int) {}
    override fun onMotionEvent(event:MotionEvent){
        if(event.actionMasked!=MotionEvent.ACTION_DOWN) return
        // Delegate first, even if focus just changed. Never replay the touch.
        try { controller.requestDelegating() }
        catch(_:Exception){ if(running)finish("触摸委托失败，已停止");return }
        if(!running)return
        if(!valid())return finish("游戏窗口变化")
        val x=event.rawX.toInt()
        val y=event.rawY.toInt()
        if(ignore(x,y) || !bounds.contains(x,y) || samples.size>=20)return
        val t=event.eventTime
        val row=mutableMapOf<String,Any>("x" to x,"y" to y,"w" to bounds.width(),"h" to bounds.height())
        latest?.takeIf { it.time in (t-1200)..t && it.time>lastDown }?.let {
            row["before"]=it.jpeg
            row["beforeMs"]=t-it.time
        }
        lastDown=t
        samples.add(row)
        pending=row
        if(samples.size>=20) handler.postDelayed({if(running)finish("已达 20 次上限")},1400)
        update()
    }

    private fun update(){
        status("录制中 · 触点 ${samples.size} · 成对 ${samples.count{it.containsKey("before") && it.containsKey("after")}} · 帧 $count")
    }

    private fun accept(shot:Shot?){
        if(!running)return
        if(!valid())return finish("游戏窗口变化")
        if(shot==null){
            if(++failures>=3)return finish("无法连续获取游戏画面")
        }else{
            failures=0
            latest=shot
            count++
            if(!registered){
                try {
                    controller.registerCallback(service.mainExecutor,this)
                    registered=true
                    val info=service.serviceInfo
                    info.flags=info.flags or flag
                    requested=true
                    service.serviceInfo=info
                } catch(_:Exception){return finish("系统未允许触摸委托")}
                handler.postDelayed({
                    if(running && !service.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled)
                        finish("系统未开启触摸探索")
                },3000)
            }
            pending?.let { row ->
                if(shot.time-lastDown>=450){
                    row["after"]=shot.jpeg
                    row["afterMs"]=shot.time-lastDown
                    pending=null
                }
            }
            update()
        }
        handler.postDelayed({capture()},380)
    }

    private fun capture(){
        if(!running)return
        if(!valid())return finish("窗口已改变")
        try {
            service.takeScreenshotOfWindow(window!!,worker,object: AccessibilityService.TakeScreenshotCallback {
                override fun onFailure(errorCode:Int){ handler.post{accept(null)} }
                override fun onSuccess(result: AccessibilityService.ScreenshotResult){
                    val shot=runCatching {
                        result.hardwareBuffer.use { buffer ->
                            if(!running || buffer.width!=bounds.width() || buffer.height!=bounds.height())return@use null
                            val hw=Bitmap.wrapHardwareBuffer(buffer,result.colorSpace) ?: return@use null
                            val raw=try{hw.copy(Bitmap.Config.ARGB_8888,false)!!}finally{hw.recycle()}
                            val w=minOf(900,raw.width/2)
                            val small=try{Bitmap.createScaledBitmap(raw,w,w*raw.height/raw.width,true)}finally{raw.recycle()}
                            try {
                                val paint=Paint().apply{color=Color.BLACK}
                                Canvas(small).apply{
                                    drawRect(0f,0f,width*.29f,height*.255f,paint)
                                    drawRect(width*.405f,height*.76f,width*.595f,height.toFloat(),paint)
                                }
                                val bytes=ByteArrayOutputStream()
                                check(small.compress(Bitmap.CompressFormat.JPEG,82,bytes))
                                Shot(result.timestamp,bytes.toByteArray())
                            }finally{small.recycle()}
                        }
                    }.getOrNull()
                    handler.post{accept(shot)}
                }
            })
        }catch(_:Exception){ finish("游戏窗口截图不可用") }
    }
}
