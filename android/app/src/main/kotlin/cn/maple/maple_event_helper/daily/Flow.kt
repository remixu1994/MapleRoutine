package cn.maple.maple_event_helper.daily

// Deliberately independent of Android so every transition can be replayed on the JVM.
enum class Phase {
    ENTER, IDENTIFY, OPEN, STARTING, RUNNING, FINISH, LEAVING, NEXT
}

data class Action(val kind:String,val next:Phase,val reason:String="")

fun decide(phase:Phase, scene:String, known:Boolean, allDone:Boolean=false):Action {
    fun act(name:String,next:Phase=phase)=Action(name,next)
    fun waitFor(why:String)=Action("hold",phase,why)
    fun stop(why:String)=Action("pause",phase,why)
    if(scene=="qq_grant" || scene=="privacy") return stop("请人工核对协议或新增授权，处理后继续")
    if(phase==Phase.NEXT && allDone && scene in setOf("login","server")) return act("desktop")
    if(scene=="completed" && known && phase in setOf(Phase.RUNNING,Phase.STARTING,Phase.FINISH))
        return act("complete",Phase.FINISH)
    if(scene in setOf("calendar","battle_report","offer")) return act("tap")
    if(phase==Phase.RUNNING) {
        return when(scene) {
            "home","progress","commission" -> waitFor("游戏日常执行中")
            "login","qq_card","qq_list" -> stop("登录状态变化，请确认账号")
            else -> act("unknown")
        }
    }
    return when(scene) {
        "login" -> if(phase in setOf(Phase.ENTER,Phase.NEXT) && !allDone) act("tap",Phase.ENTER) else act("unknown")
        "qq_card","qq_list" -> if(phase==Phase.ENTER && !allDone) act("account") else act("unknown")
        "server" -> if(phase==Phase.ENTER && !allDone) act("tap") else act("unknown")
        "home" -> when(phase) {
            Phase.ENTER -> act("menu",Phase.IDENTIFY)
            Phase.OPEN -> if(known) act("tap",Phase.STARTING) else stop("账号待核对")
            Phase.FINISH -> act("menu",Phase.LEAVING)
            else -> act("unknown")
        }
        "menu" -> if(phase in setOf(Phase.IDENTIFY,Phase.LEAVING)) act("tap") else act("unknown")
        "settings" -> when(phase) {
            Phase.IDENTIFY -> act("role")
            Phase.LEAVING -> if(known) act("tap") else stop("退出前需确认账号")
            else -> act("unknown")
        }
        "daily" -> if(phase==Phase.STARTING && known) act("tap") else act("unknown")
        "start_multi","start_single" -> if(phase==Phase.STARTING && known) act("tap",Phase.RUNNING) else act("unknown")
        "exit_confirm" -> if(phase==Phase.LEAVING && known) act("tap",Phase.NEXT) else act("unknown")
        else -> act("unknown")
    }
}

class Watch {
    private var since:Long?=null
    fun expired(unknown:Boolean,now:Long):Boolean {
        if (!unknown) since=null
        else if (since==null) since=now
        return since?.let{now-it>=30_000} ?: false
    }
}

fun distance(a:String,b:String):Double {
    if (a.length!=b.length || a.isEmpty()) return Double.MAX_VALUE
    return a.indices.sumOf { kotlin.math.abs(a[it].digitToInt(16)-b[it].digitToInt(16)) }.toDouble()/a.length
}

fun findMatch(value:String, candidates:List<String>, limit:Double, gap:Double):Int? {
    val sorted=candidates.indices.map{it to distance(value,candidates[it])}.sortedBy{it.second}
    val first=sorted.firstOrNull() ?: return null
    if(first.second>limit || (sorted.size>1 && sorted[1].second-first.second<gap)) return null
    return first.first
}
