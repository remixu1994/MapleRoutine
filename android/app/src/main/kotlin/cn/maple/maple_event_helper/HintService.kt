package cn.maple.maple_event_helper

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.hardware.display.*
import android.media.ImageReader
import android.media.projection.*
import android.os.*
import android.provider.Settings
import android.view.WindowManager
import cn.maple.maple_event_helper.overlay.HintOverlay
import cn.maple.maple_event_helper.vision.*
import cn.maple.maple_event_helper.solver.Move
import cn.maple.maple_event_helper.solver.FramePacer
import cn.maple.maple_event_helper.solver.RoundPlanner
import cn.maple.maple_event_helper.solver.TapGate
import kotlin.math.*

class HintService : Service() {
    companion object {
        @Volatile var running = false
        @Volatile var message = ""
    }
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("maple-reader")
    private lateinit var worker: Handler
    private lateinit var overlay: HintOverlay
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    @Volatile private var source: ImageReader? = null
    @Volatile private var lastArrival = 0L
    private var captureSize = Point()
    private var lastRepair = 0L
    private val monitor = object : Runnable {
        override fun run() {
            if (!running || projection == null) return
            try {
                val now = SystemClock.elapsedRealtime()
                if (!paused) {
                    val size = screenSize()
                    when {
                        size != captureSize -> configureDisplay()
                        size.x > size.y && now-lastArrival >= 3000 -> {
                            // Some devices stop updating the surface after rotation.
                            // Reuse the existing projection, with a bounded retry rate.
                            if (lastRepair == 0L || now-lastRepair >= 15000) {
                                lastRepair=now
                                configureDisplay()
                            }
                            overlay.render("断帧")
                        }
                    }
                }
                main.postDelayed(this,1000)
            } catch (e: Exception) { fail(e) }
        }
    }
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() { stopSelf() }
    }
    @Volatile private var generation = 0
    @Volatile private var paused = false
    private val planner = RoundPlanner { board,time -> engine!!.plan(board,time) }
    private var locked: Grid? = null

    private var engine: ActivityEngine? = null
    private var lastNine: String? = null
    private var previousConfig: String? = null
    private val pacer = FramePacer()
    private var lastFrame = 0L
    private val captureBuffer = CaptureBuffer()
    private var missedSince = 0L
    private var frameNumber = 0L
    @Volatile private var diagnosticDeadline = 0L
    private var lastGeneration = -1

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        thread.start()
        worker=Handler(thread.looper)
        overlay=HintOverlay(this,{ p -> paused=p; generation++ },{ stopSelf() },
            { diagnosticDeadline = SystemClock.elapsedRealtime()+2500L }) { earliest ->
            val speed = traceSpeed
            worker.post { pacer.request(speed, earliest) }
        }
    }

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int,startId: Int): Int {
        if (intent?.action=="stop" || intent==null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY
        try {
            val nm=getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("maple","守护星座",NotificationManager.IMPORTANCE_LOW))
            val stop=PendingIntent.getService(this,1,Intent(this,HintService::class.java).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startForeground(11,Notification.Builder(this,"maple")
                .setSmallIcon(R.drawable.ic_orbit).setContentTitle("枫岛活动助手")
                .setContentText("正在本机识别屏幕 · 点此停止").setOngoing(true).setContentIntent(stop).build())
            val grant=intent.getParcelableExtra<Intent>("grant") ?: error("未获得屏幕授权")
            projection=getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(Activity.RESULT_OK,grant) ?: error("无法获取屏幕，请重新授权")
            projection!!.registerCallback(callback,main)
            overlay.show()
            running=true
            message=""
            configureDisplay()
            main.postDelayed(monitor,1000)
        } catch (e: Exception) {
            fail(e)
        }
        return START_NOT_STICKY
    }

    private fun fail(e: Exception) {
        message=e.message ?: "捕获失败，请检查系统权限"
        stopSelf()
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Point {
        val wm=getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT>=30) wm.maximumWindowMetrics.bounds.let { Point(it.width(),it.height()) }
            else Point().also { wm.defaultDisplay.getRealSize(it) }
    }

    private fun configureDisplay() {
        generation++
        val size=screenSize()
        captureSize=size
        lastArrival=SystemClock.elapsedRealtime()
        overlay.resetPosition(size.x,size.y)
        // Match the real display for 2608x1200 and 1280x720. Cap very large displays.
        val scale=min(1.0, sqrt(3_800_000.0/(size.x.toDouble()*size.y)))
        val w=(size.x*scale).roundToInt()
        val h=(size.y*scale).roundToInt()
        val density=(resources.displayMetrics.densityDpi*scale).roundToInt()
        val old=source
        val reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,3)
        source=reader
        if (display==null) {
            display=projection!!.createVirtualDisplay("maple",w,h,density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.surface,null,main)
                ?: error("无法创建屏幕捕获会话")
        } else {
            display!!.resize(w,h,density)
            display!!.surface=reader.surface
        }
        old?.setOnImageAvailableListener(null,null)
        worker.post { old?.close() }
        overlay.render(if(paused) "已停" else if(w>h) "寻盘" else "横屏")
        reader.setOnImageAvailableListener({ input ->
            val epoch=generation
            try {
                input.acquireLatestImage()?.use { img ->
                    if (input !== source || epoch != generation) return@use
                    val now=SystemClock.elapsedRealtime()
                    lastArrival=now
                    if (w<h || paused || overlay.diagnosticVisible || !pacer.accept(now,prefs.getInt("hz",8))) return@use
                    if (!Settings.canDrawOverlays(this)) error("悬浮窗权限已关闭")
                    val plane=img.planes[0]
                    check(plane.pixelStride==4) { "不支持的屏幕像素格式" }
                    val frame = captureBuffer.read(img.width,img.height,plane.rowStride,plane.buffer)
                    inspect(frame,size,epoch,now)
                }
            } catch (e: Exception) {
                main.post { if (epoch==generation && input===source) fail(e) }
            }
        },worker)
    }

    private fun clearBoard() {
        planner.clear()
        locked=null
    }
    // One user-requested thumbnail, generated before drawing the diagnostic panel.
    // Keep the full-size capture on the worker and never write images to disk.
    private fun diagnose(f: Frame, screen: Point, epoch: Int, now: Long, r: Reading?) {
        val deadline = diagnosticDeadline
        if (deadline == 0L || now > deadline) return
        diagnosticDeadline=0L
        val w=400
        val h=max(1,w*f.h/f.w)
        val colors=IntArray(w*h) { i ->
            f.rgb((i%w)*f.w/w,(i/w)*f.h/h) or 0xff000000.toInt()
        }
        val preview=Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888)
        val grid=r?.grid ?: Grid.estimate(f.w,f.h)
        val purple=f.purpleSamples(grid)
        val hits=r?.board?.count { it>0 } ?: 0
        val state=when {
            r==null -> "黑屏"
            !r.visible -> "未匹配"
            r.blocked -> "倒计时"
            r.dragging -> "拖动中"
            else -> r.mode
        }
        val detail="屏幕 ${screen.x}×${screen.y}   取帧 ${f.w}×${f.h}"
        val stats="$state   紫色 $purple/108   数字 $hits/130   #$frameNumber"
        main.post {
            if (epoch==generation && running && !paused) overlay.showDiagnostic(preview,detail,stats)
        }
    }

    private fun inspect(f: Frame, screen: Point, epoch: Int, now: Long) {
        frameNumber++
        val nine=prefs.getString("nine",null)
        val config=prefs.getString("grid",null)
        if (engine==null || nine!=lastNine) {
            engine=StarActivity(this)
            lastNine=nine
            clearBoard()
        }
        if (lastGeneration!=epoch || previousConfig!=config || now-lastFrame>2000) clearBoard()
        previousConfig=config
        lastGeneration=epoch
        lastFrame=now
        var confirmed: IntArray? = null
        fun update(label: String, grid: Grid?=null, move: Move?=null,verified: Boolean=false) {
            // Capture the immutable summary on the worker thread alongside its move.
            val opening = if (move != null) planner.opening else null
            val forecast = if (grid != null) planner.forecast else null
            main.post {
                if (epoch==generation && !paused && running) overlay.render(label,grid,move,opening,if (verified) now else null,confirmed,forecast)
            }
        }
        if (f.isBlack()) {
            diagnose(f,screen,epoch,now,null)
            clearBoard()
            update("黑屏")
            return
        }
        val prior = locked
        val r=engine!!.read(f,prior ?: savedGrid(f.w,f.h))
        diagnose(f,screen,epoch,now,r)
        val count=r.board.count { it>0 }
        if (!r.visible) {
            clearBoard()
            if (missedSince==0L) missedSince=now
            update(if (now-missedSince>=2000) "未匹配" else "寻盘")
            return
        }
        missedSince=0L
        if (r.blocked) {
            clearBoard()
            update("等待")
            return
        }
        if (!r.dragging && (count==0 || (locked==null && count<2))) {
            clearBoard()
            update(if (-1 in r.board) "校准" else if (count==0) "结束" else "无解")
            return
        }
        // A recovered grid supersedes stale saved coordinates for this session.
        // Never rewrite the user's calibration while playing.
        val relocating = prior != null && prior != r.grid
        if (!r.dragging && (count>=12 || prior!=null)) locked=r.grid
        // Two identical frames are required before planning. Surface the
        // detection state immediately, even on a slow first solve.
        if (prior == null && !r.dragging && count >= 12) update("识别")
        val move=planner.update(r.board,r.dragging,now,activeSpeed)
        if (planner.ready && !r.dragging && !relocating) confirmed = r.board
        val actual=Grid.from(r.grid.normalized(f.w,f.h),screen.x,screen.y)
        if (move==null) {
            update(when {
                !planner.ready -> "识别"
                r.board.contains(-1) -> "校准"
                else -> "无解"
            },if (planner.ready) actual else null)
        } else {
            val verified = confirmed != null && TapGate.valid(move,r.board) &&
                actual.valid(screen.x,screen.y) && actual.dx/actual.dy in .85f..1.15f
            update("+${move.score}",actual,move,verified)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (running) try { configureDisplay() } catch (e: Exception) { fail(e) }
    }

    override fun onDestroy() {
        running=false
        main.removeCallbacks(monitor)
        generation++
        source?.setOnImageAvailableListener(null,null)
        display?.release()
        projection?.unregisterCallback(callback)
        projection?.stop()
        worker.post { source?.close() }
        thread.quitSafely()
        overlay.close()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
