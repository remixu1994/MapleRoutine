package cn.maple.maple_event_helper.mcp

internal fun isObservation(name:String)=name=="screenshot" || name=="get_ui_tree" || name=="get_game_scene"

// A notification can invalidate a frame even when the same window remains on
// screen. Only a fresh, read-only capture may be scheduled in that case.
internal data class CaptureWindow(val session:Long,val version:Long,val id:Int,val app:String,val w:Int,val h:Int,val epoch:Long=0){
    fun canRecapture(name:String,current:CaptureWindow?,attempt:Int):Boolean =
        attempt==0 && isObservation(name) && current!=null &&
        current.version!=version && current==copy(version=current.version)
}

internal val safeScenes=setOf("home","daily","start_multi","start_single","completed","progress","menu","calendar","battle_report")
internal enum class SceneAccess { NORMAL, PREVIEW, DISABLED, NO_ACTION, PRIVATE }
internal fun sceneAccess(scene:String,name:String,enabled:Boolean):SceneAccess=when {
    scene in safeScenes->SceneAccess.NORMAL
    scene !in setOf("unknown","commission","offer")->SceneAccess.PRIVATE
    !isObservation(name)->SceneAccess.NO_ACTION
    !enabled->SceneAccess.DISABLED
    else->SceneAccess.PREVIEW
}
