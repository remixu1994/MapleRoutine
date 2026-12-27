package cn.maple.maple_event_helper

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import cn.maple.maple_event_helper.vision.*
import cn.maple.maple_event_helper.daily.*
import cn.maple.maple_event_helper.solver.PlayTime
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private var pending: MethodChannel.Result? = null
    private var photo: Frame? = null
    private var selection: Grid? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        cn.maple.maple_event_helper.mcp.PhoneActions.attach(this,flutterEngine.dartExecutor.binaryMessenger,executor)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger,"maple/star").setMethodCallHandler { call, result ->
            try {
                when(call.method) {
                    "trialResults" -> result.success(DailyService.active?.studio?.trialRows.orEmpty())
                    "clearTrial" -> {
                        DailyService.active?.studio?.trialRows=emptyList()
                        result.success(null)
                    }
                    "studio" -> {
                        val journal=ScriptJournal(this)
                        val studio=DailyService.active?.studio
                        val id=call.argument<String>("module")?:journal.module
                        require(id in moduleTitles)
                        when(val op=call.argument<String>("op")!!){
                            "state"->Unit
                            "record"->journal.recording=call.argument<Boolean>("value")!!
                            "overlay"->journal.overlay=call.argument<Boolean>("value")!!
                            "preview"->checkNotNull(studio){"请先开启日常调度服务"}.show(id,"示例 · 画面未变化，请核对","warning")
                            "previewToolbar"->checkNotNull(studio){"请先开启日常调度服务"}.previewToolbar()
                            "module"->{
                                check(studio?.active!=true){"请先停止示范或回放"}
                                journal.module=id
                                journal.message("")
                            }
                            "teach","play","basic","trial"->{
                                check(hasWindowFocus()){"请在手机前台启动"}
                                checkNotNull(studio){"请先开启日常调度服务"}.start(id,op)
                            }
                            "stop"->studio?.stop("已停止脚本")
                            "clear"->journal.clear(id)
                            "delete"->{
                                check(studio?.active!=true)
                                journal.save(id,org.json.JSONArray())
                                journal.message("已移除示范")
                            }
                            else->error("未知操作")
                        }
                        result.success(journal.snapshot())
                    }
                    "daily" -> {
                        val daily=DailyStore(this)
                        when(val op=call.argument<String>("op")!!) {
                            "state" -> Unit
                            "service" -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            "notify" -> if(Build.VERSION.SDK_INT>=33 && !getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()){
                                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),58)
                            }else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
                            "schedule" -> daily.schedule(call.argument<Int>("value")!!)
                            "usb","approved" -> daily.p.edit().putBoolean(op,call.argument<Boolean>("value")!!).apply()
                            "bind" -> bindRole(daily,call.argument<Int>("value")!!,daily.p.getString("pendingRole",null)?:error("没有待绑定的角色"))
                            "import" -> {
                                check(pending==null && daily.status=="idle"){"请先停止任务"}
                                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
                                    addCategory(Intent.CATEGORY_OPENABLE);type="*/*"
                                },43)
                                pending=result
                                return@setMethodCallHandler
                            }
                            else -> daily.command(op)
                        }
                        result.success(daily.state())
                    }
                    "state" -> result.success(mapOf(
                        "overlay" to Settings.canDrawOverlays(this),
                        "running" to HintService.running,
                        "tapMode" to prefs.getBoolean("tapMode",false),
                        "gestures" to (StarGestureService.active != null),
                        "message" to HintService.message,
                        "hz" to prefs.getInt("hz",8),
                        "speed" to traceSpeed.id,
                        "width" to prefs.getInt("width",3),
                        "color" to prefs.getInt("color",0),
                        "manual" to prefs.contains("grid"),
                        "nine" to prefs.contains("nine")
                    ))
                    "settings" -> {
                        val editor = prefs.edit()
                        for (key in listOf("hz","width","color","speed"))
                            call.argument<Int>(key)?.let { editor.putInt(key,it) }
                        editor.apply()
                        result.success(null)
                    }
                    "reset" -> {
                        prefs.edit().remove("grid").remove("ratio").apply()
                        result.success(null)
                    }
                    "tapMode" -> {
                        val enabled = call.argument<Boolean>("enabled") == true
                        prefs.edit().putBoolean("tapMode",enabled).apply()
                        if (enabled && StarGestureService.active == null) {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                        result.success(null)
                    }
                    "permission" -> {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                        result.success(null)
                    }
                    "start","pick" -> {
                        check(pending == null) { "请先完成当前操作" }
                        val capture = call.method == "start"
                        val intent = if (capture) {
                            check(DailyService.active?.studio?.active!=true){"请先停止脚本示范或回放"}
                            check(DailyStore(this).status!="running"){"请先暂停日常调度"}
                            check(Settings.canDrawOverlays(this)) { "请先授权显示悬浮窗" }
                            check(!HintService.running) { "助手正在运行" }
                            val manager = getSystemService(MediaProjectionManager::class.java)
                            if (Build.VERSION.SDK_INT >= 34) manager.createScreenCaptureIntent(
                                MediaProjectionConfig.createConfigForDefaultDisplay()
                            ) else manager.createScreenCaptureIntent()
                        } else Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        startActivityForResult(intent, if(capture) 41 else 42)
                        pending = result
                    }
                    "stop" -> {
                        stopService(Intent(this,HintService::class.java))
                        result.success(null)
                    }
                    "nine" -> {
                        val index = call.argument<Int>("index")!!
                        background(result) {
                            val glyph = photo!!.glyph(selection!!,index)
                            check(glyph.sumOf { it.countOneBits() } in 200..620) { "请点选一颗清晰的数字 9" }
                            prefs.edit().putString("nine",glyph.joinToString(" ") { it.toString(16) }).apply()
                            analyze(photo!!,selection)
                        }
                    }
                    "clearNine" -> {
                        prefs.edit().remove("nine").apply()
                        result.success(null)
                    }
                    "calibrate" -> {
                        val values = call.argument<List<Number>>("grid")!!
                        background(result) {
                            val frame = photo!!
                            val grid = Grid.from(values,frame.w,frame.h)
                            check(grid.valid(frame.w,frame.h)) { "校准点超出棋盘" }
                            val data = analyze(frame,grid)
                            check(data["visible"] == true) { "未找到棋盘，请重新选择两个角的星星中心" }
                            saveGrid(selection!!,frame.w,frame.h)
                            data
                        }
                    }
                    "releasePhoto" -> {
                        executor.execute { photo = null; selection = null }
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            } catch (e: Exception) {
                result.error("android",e.message,null)
            }
        }
    }

    private fun background(result: MethodChannel.Result, action: () -> Any) {
        executor.execute {
            try {
                val response = action()
                runOnUiThread { result.success(response) }
            } catch(e: Exception) {
                runOnUiThread { result.error("image",e.message ?: "无法识别图片",null) }
            }
        }
    }

    private fun analyze(f: Frame, grid: Grid?): Map<String,Any> {
        val engine = StarActivity(this)
        val r = engine.read(f,grid)
        selection = r.grid
        val time = PlayTime.initial(r.board,activeSpeed)
        val plan = engine.plan(r.board,time)
        val estimate = plan.summarize(r.board,time)
        val move = plan.moves.firstOrNull()
        return mapOf("grid" to r.grid.normalized(f.w,f.h),"board" to r.board.toList(),
            "blocked" to r.blocked,"visible" to r.visible,
            "total" to estimate.points, "steps" to estimate.steps,
            "covered" to estimate.covered, "stars" to estimate.stars,
            "clearLabel" to estimate.label, "clears" to estimate.clears,
            "bonus" to (estimate.bonus ?: -1), "overtime" to estimate.overtime,
            "cells" to (move?.cells?.toList() ?: emptyList<Int>()),"score" to (move?.score ?: 0))
    }

    private fun load(uri: Uri): Map<String,Any> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,options) }
        require(options.outWidth > 0 && options.outHeight > 0) { "不支持的图片格式" }
        while (maxOf(options.outWidth,options.outHeight)/options.inSampleSize.coerceAtLeast(1)>3200)
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1)*2
        options.inJustDecodeBounds = false
        val bmp = contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,options) }
            ?: error("无法读取图片")
        val w = bmp.width
        val h = bmp.height
        require(w > h && h >= 300) { "请选择清晰的横屏游戏截图" }
        val frame = Frame(w,h,IntArray(w*h))
        bmp.getPixels(frame.pixels,0,w,0,0,w,h)
        val bytes = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG,92,bytes)
        bmp.recycle()
        photo = frame
        return analyze(frame,savedGrid(w,h)) + mapOf("image" to bytes.toByteArray(),"ratio" to w.toDouble()/h)
    }

    @Deprecated("Android activity result forwarding")
    override fun onActivityResult(requestCode: Int,resultCode: Int,data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if (requestCode !in 41..43) return
        val reply = pending ?: return
        pending = null
        if (resultCode != Activity.RESULT_OK || data == null) {
            reply.success(null)
            return
        }
        if (requestCode == 43) {
            background(reply) {
                val store=DailyStore(this)
                store.install(data.data?:error("未选择技能包"))
                store.state()
            }
        } else if (requestCode == 42) {
            background(reply) { load(data.data ?: error("未选择图片")) }
        } else try {
            startForegroundService(Intent(this,HintService::class.java).putExtra("grant",data))
            reply.success(true)
        } catch (e: Exception) {
            reply.error("capture",e.message,null)
        }
    }

    override fun onDestroy() {
        cn.maple.maple_event_helper.mcp.PhoneActions.detach(this)
        executor.shutdown()
        super.onDestroy()
    }
}
