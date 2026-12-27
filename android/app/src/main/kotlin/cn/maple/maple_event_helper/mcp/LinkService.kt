package cn.maple.maple_event_helper.mcp

import android.app.*
import android.content.*
import android.os.*
import cn.maple.maple_event_helper.MainActivity
import io.flutter.plugin.common.MethodChannel

/** This service is started only from the visible pairing screen. No boot receiver or auto-start. */
class LinkService:Service(){
    companion object {
        private const val id=970
        private const val channel="mcp-control"
        var bridge:MethodChannel?=null
        private var instance:LinkService?=null
        private var expires=0L
        var address=""
            private set
        var preview=false
            private set
        var control=false
            private set
        private var lastPing=0L
        private var missed=false
        fun heartbeat(){
            if(!enabled || testing)return
            lastPing=SystemClock.elapsedRealtime()
            if(missed)instance?.getSystemService(NotificationManager::class.java)?.cancel(id+1)
            missed=false
        }
        var session=0L
            private set
        val enabled get()=address.isNotEmpty() && (!testing || remaining()>0)
        val testing get()=address=="127.0.0.1"
        fun startPractice(){
            check(address.isEmpty()){"请先断开远程连接"}
            val current=++session
            address="127.0.0.1"
            control=true
            expires=SystemClock.elapsedRealtime()+45000L
            Handler(Looper.getMainLooper()).postDelayed({
                if(testing && current==session) close()
            },45000L)
        }
        fun remaining()=maxOf(0L,expires-SystemClock.elapsedRealtime())
        fun start(ctx:Context,ip:String,allow:Boolean,allowPreview:Boolean) {
            check(!enabled && wifi(ctx)==ip){"请连接家庭 Wi-Fi 后重试"}
            check(ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()){"请先允许助手显示通知"}
            session++
            address=ip
            control=allow
            preview=allowPreview
            expires=0
            lastPing=0L;missed=false
            ctx.getSystemService(NotificationManager::class.java).cancel(id+1)
            try{ctx.startForegroundService(Intent(ctx,LinkService::class.java))}
            catch(e:Exception){close();throw e}
        }
        var captureEpoch=0L
            private set
        fun invalidateCaptures(){
            captureEpoch++
            PhoneActions.invalidate()
        }
        fun updatePreview(value:Boolean){
            check(enabled && !testing)
            preview=value
            invalidateCaptures()
        }
        fun close(){
            session++
            expires=0;address="";control=false;preview=false
            PhoneActions.invalidate()
            instance?.stopSelf()
            bridge?.invokeMethod("closed",null)
        }
    }
    private val handler=Handler(Looper.getMainLooper())
    private fun warn(message:String){
        val open=PendingIntent.getActivity(this,id,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val notice=Notification.Builder(this,channel)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("MCP 连接提醒").setContentText(message)
            .setContentIntent(open).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java).notify(id+1,notice)
    }
    private val screen=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){
            // Suspend input and invalidate all outstanding captures across sleep.
            invalidateCaptures()
            if(testing)close()
        }
    }
    private val guard=object:Runnable{
        override fun run(){
            if(testing)return
            if(!enabled || !getSystemService(NotificationManager::class.java).areNotificationsEnabled()){
                close();return
            }
            if(wifi(this@LinkService)!=address){
                warn("Wi-Fi 已变化，请在助手中重新开启连接")
                close();return
            }
            if(lastPing>0 && !missed && SystemClock.elapsedRealtime()-lastPing>75000){
                missed=true
                warn("超过 75 秒未收到 Hermes 心跳，请检查连接或调用 reconnect")
            }
            handler.postDelayed(this,2000L)
        }
    }
    override fun onCreate(){
        super.onCreate()
        instance=this
        val filter=IntentFilter(Intent.ACTION_SCREEN_OFF)
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,filter,RECEIVER_NOT_EXPORTED)
        else registerReceiver(screen,filter)
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action=="end" || !enabled){close();stopSelf();return START_NOT_STICKY}
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(channel,"MCP 连接",NotificationManager.IMPORTANCE_DEFAULT))
        val quit=PendingIntent.getService(this,id,Intent(this,LinkService::class.java).setAction("end"),PendingIntent.FLAG_IMMUTABLE)
        val open=PendingIntent.getActivity(this,id,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val n=Notification.Builder(this,channel)
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentTitle(if(control)"MCP · 已允许远程操作" else "MCP · 只读连接")
            .setContentText("仅 Wi-Fi · 后台连接 · 息屏暂停操作")
            .setOngoing(true).setContentIntent(open).setDeleteIntent(quit)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,"立即断开",quit).build()).build()
        startForeground(id,n)
        handler.removeCallbacks(guard);handler.post(guard)
        return START_NOT_STICKY
    }
    override fun onBind(intent:Intent?)=null
    override fun onTaskRemoved(rootIntent:Intent?){close()}
    override fun onDestroy(){
        handler.removeCallbacksAndMessages(null)
        runCatching{unregisterReceiver(screen)}
        if(instance===this){instance=null;if(enabled && !testing) close()}
        super.onDestroy()
    }
}
