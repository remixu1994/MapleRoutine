package cn.maple.maple_event_helper.daily

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal const val DAILY="daily"
internal const val GUILD="guild"
internal val moduleTitles=mapOf(DAILY to "日常任务",GUILD to "公会任务","practice" to "操作练习","hermes" to "Hermes")
internal val sceneNames=mapOf(
    "home" to "游戏主界面","menu" to "右侧菜单","daily" to "日常助手",
    "start_multi" to "多项任务确认","start_single" to "单项任务确认",
    "progress" to "执行中","completed" to "全部完成","calendar" to "活动日历",
    "battle_report" to "战斗报告","settings" to "环境设置","server" to "选择服务器",
    "exit_confirm" to "退出确认","offer" to "活动弹窗","practice" to "练习页",
    "unknown" to "待识别画面","login" to "登录页","commission" to "委托","privacy" to "协议页")
internal fun displayScene(scene:String)=if(scene.startsWith("qq_"))"账号授权" else sceneNames[scene]?:scene

// Only app-supplied, bounded metadata is retained. No screen pixels, input text,
// account labels, bearer tokens, arbitrary tool arguments or accessibility trees.
internal class ScriptJournal(ctx:Context) {
    private val prefs=ctx.getSharedPreferences("studio-v1",Context.MODE_PRIVATE)
    var overlay:Boolean
        get()=prefs.getBoolean("overlay",true)
        set(value){prefs.edit().putBoolean("overlay",value).apply();if(!value)DailyService.active?.studio?.hide()}
    var recording:Boolean
        get()=prefs.getBoolean("record",false)
        set(value){prefs.edit().putBoolean("record",value).apply()}
    var module:String
        get()=prefs.getString("module",DAILY)!!
        set(value){require(value==DAILY||value==GUILD);prefs.edit().putString("module",value).apply()}
    fun begin(id:String){
        prefs.edit().putLong("start.$id",System.currentTimeMillis()).apply()
    }
    private fun array(key:String)=runCatching{JSONArray(prefs.getString(key,"[]"))}.getOrElse{JSONArray()}
    fun history(id:String)=array("events.$id")
    fun steps(id:String)=array("steps.$id")
    fun summary(id:String)=JSONArray().apply{
        val list=steps(id)
        for(i in 0 until list.length())put(publicStep(list.getJSONObject(i)))
    }
    fun save(id:String,steps:JSONArray){
        require(id==DAILY||id==GUILD)
        prefs.edit().putString("steps.$id",steps.toString()).apply()
    }
    fun clear(id:String){prefs.edit().remove("events.$id").apply()}
    fun event(id:String,action:String,level:String="running",scene:String="",point:Point?=null,
              elapsed:Long?=null,source:String="local",details:JSONObject?=null,show:Boolean=true){
        if(show && overlay) DailyService.active?.studio?.show(id,action,level)
        if(!recording)return
        val now=System.currentTimeMillis()
        val row=JSONObject().put("time",now).put("run",prefs.getLong("start.$id",0))
            .put("action",action.take(120)).put("level",level).put("source",source)
        val sensitive=scene.startsWith("qq_") || scene in setOf("login","privacy","settings","server")
        if(scene.isNotEmpty())row.put("scene",if(sensitive)"private" else scene)
        if(point!=null && !sensitive)row.put("x",point.x).put("y",point.y).put("width",1920).put("height",864)
        if(details!=null && !sensitive)row.put("gesture",details)
        if(elapsed!=null)row.put("duration_ms",elapsed.coerceAtLeast(0L))
        val rows=history(id)
        while(rows.length()>=160)rows.remove(0)
        rows.put(row)
        prefs.edit().putString("events.$id",rows.toString()).apply()
    }
    fun snapshot():String {
        val service=DailyService.active
        val view=JSONObject().put("overlay",overlay).put("recording",recording).put("module",module)
            .put("service",service!=null).put("active",service?.studio?.mode?:"")
            .put("daily",steps(DAILY).length())
            .put("guild",steps(GUILD).length()).put("steps",summary(module))
            .put("hermes",history("hermes")).put("practice",history("practice"))
            .put("events",history(module)).put("message",prefs.getString("message",""))
        return view.toString()
    }
    fun message(text:String){prefs.edit().putString("message",text).apply()}
    fun historyReport(id:String):String{
        require(id in moduleTitles)
        val source=history(id)
        val rows=JSONArray()
        for(i in maxOf(0,source.length()-40) until source.length())rows.put(source.get(i))
        return JSONObject().put("module",id).put("recording",recording)
            .put("events",rows).put("demonstration",summary(id)).toString()
    }
}
