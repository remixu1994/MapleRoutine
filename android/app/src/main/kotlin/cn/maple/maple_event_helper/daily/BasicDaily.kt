package cn.maple.maple_event_helper.daily

/** One pass through the left-hand shortcuts. Never retry a sent gesture blindly. */
internal class BasicDaily {
    enum class Stage(val prompt:String) {
        OPEN("检查组队状态"), TEAM("等待组队面板"), LEAVING("核对退出队伍提示"), SOLO("等待退出队伍"),
        DAILY("等待每日任务与玩法"), CONFIRM("核对日常助手确认框"), SENT("已发送开始确认")
    }
    data class Tap(val label:String,val x:Int,val y:Int,val next:Stage)
    var stage=Stage.OPEN
        private set

    fun decide(hud:Boolean, team:Boolean, leaveY:Int?, solo:Boolean,
               assistant:Boolean, execute:Boolean, confirm:Boolean):Tap? {
        if(stage==Stage.CONFIRM && confirm)
            return Tap("确认启动日常",1138,636,Stage.SENT)
        if(!hud || confirm) return null
        return when(stage) {
            Stage.OPEN,Stage.TEAM,Stage.LEAVING,Stage.SOLO -> when {
                !team && stage==Stage.OPEN -> Tap("打开组队面板",117,324,Stage.TEAM)
                !team -> null
                solo && leaveY==null && assistant -> Tap("未组队，打开日常助手",117,392,Stage.DAILY)
                !solo && leaveY!=null && stage in setOf(Stage.OPEN,Stage.TEAM) -> Tap("退出队伍",190,leaveY,Stage.LEAVING)
                else -> null
            }
            Stage.DAILY -> if(!team && execute) Tap("点击每日任务与玩法",320,265,Stage.CONFIRM) else null
            else -> null
        }
    }

    fun confirmLeave():Tap? = if(stage==Stage.LEAVING)
        Tap("确认退出队伍",1138,636,Stage.SOLO) else null

    fun sent(tap:Tap) { stage=tap.next }
}
