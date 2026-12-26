package cn.maple.maple_event_helper.daily

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter

internal const val NOTIFY=392
internal const val LABEL="日常调度"
internal fun today()=LocalDate.now().toString()
internal class DailyStore(val ctx:Context) {
    val p=ctx.getSharedPreferences("daily",Context.MODE_PRIVATE)
    val status get()=p.getString("status","idle")!!
    val phase get()=Phase.valueOf(p.getString("phase","ENTER")!!)
    val mask get()=if(p.getString("date","")==today()) p.getInt("mask",0) else 0
    val account get()=p.getInt("account",-1)
    val usb get()=p.getBoolean("usb",false)
    val note get()=p.getString("note","尚未执行")!!
    val packFile get()=File(ctx.filesDir,"daily.json")
    val logs get()=File(ctx.filesDir,"daily-report").also{it.mkdirs()}
    fun pack()=Pack(if(packFile.isFile) packFile.readText() else
        ctx.assets.open("flutter_assets/assets/daily/daily.json").bufferedReader().use{it.readText()})
    fun install(uri:Uri) {
        check(status=="idle"){"先停止调度再更新技能"}
        val bytes=ctx.contentResolver.openInputStream(uri)!!.use{input->
            val buf=java.io.ByteArrayOutputStream()
            val chunk=ByteArray(8192)
            while(true){
                val n=input.read(chunk)
                if(n<0) break
                require(buf.size()+n<=512*1024){"文件超过 512 KB"}
                buf.write(chunk,0,n)
            }
            buf.toByteArray()
        }
        val pack=Pack(bytes.toString(Charsets.UTF_8))
        val target=android.util.AtomicFile(packFile)
        val out=target.startWrite()
        try{out.write(bytes);target.finishWrite(out)}catch(e:Exception){target.failWrite(out);throw e}
        p.edit().putInt("packVersion",pack.version).apply()
    }
    fun record(msg:String) {
        val date=LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))
        val file=File(logs,"events.txt")
        runCatching {
            if(file.length()>100000) file.writeText(file.readLines().takeLast(180).joinToString("\n")+"\n")
            file.appendText("$date  ${"ABC".getOrNull(account)?:'-'}  $phase  $msg\n")
        }
    }
    fun update(mode:String,msg:String,alert:Boolean=true) {
        if(status!=mode || note!=msg){
            record(msg)
            val severity=when{
                mode=="paused"->"error"
                mode=="locked" || msg.startsWith("未识别")->"warning"
                mode=="idle"->"done"
                else->"running"
            }
            ScriptJournal(ctx).event(DAILY,msg,severity)
        }
        p.edit().putString("status",mode).putString("note",msg).apply()
        if(alert) notify(msg)
    }
    fun notify(msg:String) {
        val nm=ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("daily",LABEL,NotificationManager.IMPORTANCE_DEFAULT))
        val open=Intent(ctx,cn.maple.maple_event_helper.MainActivity::class.java)
        val n=Notification.Builder(ctx,"daily")
            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("枫岛 · 日常  ${mask.countOneBits()}/3")
            .setContentText(msg).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx,99,open,PendingIntent.FLAG_IMMUTABLE))
        if(status=="running" || status=="paused" || status=="locked") {
            for((cmd,title) in listOf((if(status=="running") "pause" to "暂停" else "resume" to "继续"),"stop" to "停止")){
                val intent=Intent(ctx,ScheduleReceiver::class.java).setAction(cmd)
                n.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,title,
                    PendingIntent.getBroadcast(ctx,cmd.hashCode(),intent,PendingIntent.FLAG_IMMUTABLE)).build())
            }
        }
        runCatching{nm.notify(NOTIFY,n.build())}
    }

    fun state()=mapOf("mode" to status,"note" to note,"mask" to mask,"account" to account,
        "enabled" to (DailyService.active!=null),"sdk" to Build.VERSION.SDK_INT,"usb" to usb,
        "time" to p.getInt("time",-1),"needBind" to p.contains("pendingRole"),
        "version" to p.getInt("packVersion",1),"approved" to p.getBoolean("approved",false),
        "aliases" to p.contains("identity0"),"notify" to ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
        "log" to runCatching{File(logs,"events.txt").readLines().takeLast(8).reversed()}.getOrDefault(emptyList()))

    fun schedule(minutes:Int) {
        require(minutes in -1..1439)
        val am=ctx.getSystemService(AlarmManager::class.java)
        val pending=PendingIntent.getBroadcast(ctx,81,Intent(ctx,ScheduleReceiver::class.java).setAction("tick"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        p.edit().putInt("time",minutes).apply()
        am.cancel(pending)
        if(minutes<0)return
        val now=ZonedDateTime.now()
        var next=now.withHour(minutes/60).withMinute(minutes%60).withSecond(0).withNano(0)
        if(!next.isAfter(now)) next=next.plusDays(1)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.toInstant().toEpochMilli(),pending)
    }

    fun command(cmd:String) {
        val service=DailyService.active
        when(cmd) {
            "pause","stop" -> {
                service?.cancel()
                if(cmd=="stop") {
                    p.edit().remove("pendingRole").remove("deferred").putString("phase","ENTER").putInt("account",-1).apply()
                    update("idle","已停止，保留今日完成进度")
                } else if(status=="running") update("paused","已手动暂停")
            }
            "start","resume","tick","unlock" -> {
                if(service?.studio?.active==true){
                    if(cmd!="unlock")update("paused","请先退出示范或回放")
                    return
                }
                if(status=="running" && service?.live==true) return
                if(cmd=="tick" && status in setOf("running","locked","paused") && p.getString("date","")==today())return
                if(cmd=="unlock" && status!="locked")return
                if(status=="paused" && cmd=="start")return
                if(cmd=="unlock" && p.getString("date","")!=today()){
                    update("idle","已跨日，等待下一次调度");return
                }
                if(p.getString("date","")!=today()){
                    p.edit().putInt("mask",0).putString("date",today()).putInt("account",-1)
                        .putString("phase","ENTER").remove("pendingRole").apply()
                }
                if(mask==7 && phase !in setOf(Phase.FINISH,Phase.LEAVING,Phase.NEXT)){
                    update("idle","今天已完成三个账号");return
                }
                if(p.contains("pendingRole")){update("paused","请在助手中核对角色归属");return}
                if(ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked){
                    update("locked","等待解锁后补跑");return
                }
                if(service==null || Build.VERSION.SDK_INT<30){
                    update("paused","请开启日常调度无障碍服务（Android 11+）");return
                }
                if(cn.maple.maple_event_helper.HintService.running){
                    update("paused","请先停止守护星座");return
                }
                service.begin()
            }
            "status" -> Unit
            else -> error("无效命令")
        }
    }
}

class ScheduleReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val store=DailyStore(context)
        when(intent.action){
            "tick",Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED -> {
                val minutes=store.p.getInt("time",-1)
                if(minutes<0)return
                store.schedule(minutes)
                if(intent.action=="tick" || LocalTime.now().toSecondOfDay()/60>=minutes)store.command("tick")
            }
            "pause","stop","resume" -> store.command(intent.action!!)
        }
    }
}

// Android's DUMP permission restricts this exported interface to the shell and privileged callers.
// The user must additionally enable USB diagnostics inside this app.
class ControlReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val store=DailyStore(context)
        try{
            check(store.usb){"请先在日常调度页开启 USB 联调"}
            val cmd=intent.getStringExtra("cmd") ?: error("无效命令")
            require(cmd in setOf("start","pause","resume","stop","status"))
            store.command(cmd)
            setResult(1,"${store.status}| 今日 ${store.mask.countOneBits()}/3 · ${store.note}",null)
        }catch(e:Exception){setResult(0,e.message,null)}
    }
}
