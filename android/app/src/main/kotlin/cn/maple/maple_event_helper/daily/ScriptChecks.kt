package cn.maple.maple_event_helper.daily

import kotlin.math.abs

internal fun insideBoard(x:Int,y:Int)=x in 32..1888 && y in 30..831

/** Mean difference between the 16-level luminance samples of two equal grids. */
private fun near(ref:String,value:String,threshold:Double):Boolean{
    if(ref.length!=value.length || ref.isEmpty())return false
    var total=0
    for(i in ref.indices){
        val a=ref[i].digitToIntOrNull(16)?:return false
        val b=value[i].digitToIntOrNull(16)?:return false
        total+=abs(a-b)
    }
    return total<=threshold*ref.length
}

internal fun stepMatches(expectedScene:String,scene:String,expectedLocal:String,local:String,
                         expectedCenter:String,center:String)=
    expectedScene==scene && near(expectedLocal,local,1.6) &&
        near(expectedCenter,center,if(scene=="unknown")1.15 else 2.5)

internal fun resultMatches(expectedScene:String,scene:String,expectedCenter:String,center:String)=
    expectedScene==scene && near(expectedCenter,center,1.15)
