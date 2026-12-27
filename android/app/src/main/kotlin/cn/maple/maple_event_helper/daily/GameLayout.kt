package cn.maple.maple_event_helper.daily

import kotlin.math.roundToInt

/** Horizontal coordinates are local to a left, middle or right aligned game layer. */
internal class GameLayout(val width:Int,val height:Int) {
    enum class Anchor { LEFT, CENTER, RIGHT }
    val supported = height>=720 && width.toDouble()/height in 1.76..2.42
    val scale=height/864f
    fun origin(anchor:Anchor)=when(anchor){
        Anchor.LEFT -> 0f
        Anchor.CENTER -> (width-1920*scale)/2
        Anchor.RIGHT -> width-1920*scale
    }
    fun x(anchor:Anchor,ref:Int)=(origin(anchor)+ref*scale).roundToInt()
    fun y(ref:Int)=(ref*scale).roundToInt()
}
