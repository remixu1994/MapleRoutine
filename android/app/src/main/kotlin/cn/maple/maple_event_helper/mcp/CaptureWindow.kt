package cn.maple.maple_event_helper.mcp

internal fun isObservation(name:String)=name=="screenshot" || name=="get_ui_tree"

// A notification can invalidate a frame even when the same window remains on
// screen. Only a fresh, read-only capture may be scheduled in that case.
internal data class CaptureWindow(val session:Long,val version:Long,val id:Int,val app:String,val w:Int,val h:Int){
    fun canRecapture(name:String,current:CaptureWindow?,attempt:Int):Boolean =
        attempt==0 && isObservation(name) && current!=null &&
        current.version!=version && current==copy(version=current.version)
}
