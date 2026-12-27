package cn.maple.maple_event_helper.daily

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.json.JSONObject

internal class BasicVision(raw:String) {
    private val data=JSONObject(raw)
    private val panels=PanelMatcher(data.getJSONObject("panels"))
    private val checks=data.getJSONArray("rules").let { rules ->
        List(rules.length()) { i ->
            val rule=rules.getJSONObject(i)
            val boxes=rule.getJSONArray("checks")
            rule.getString("id") to List(boxes.length()){ Descriptor(boxes.getJSONObject(it)) }
        }.groupBy({it.first},{it.second})
    }

    // Preserve aspect ratio. Keep modal and edge layers separate on narrow screens.
    fun read(bitmap:Bitmap,layout:GameLayout,pack:Pack):Pair<Screen,String> {
        val target=Bitmap.createBitmap(960,432,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(target)
            val paint=Paint(Paint.FILTER_BITMAP_FLAG)
            fun layer(anchor:GameLayout.Anchor,left:Int,right:Int){
                canvas.save()
                canvas.clipRect(left,0,right,432)
                canvas.scale(.5f/layout.scale,.5f/layout.scale)
                canvas.translate(-layout.origin(anchor),0f)
                canvas.drawBitmap(bitmap,null,android.graphics.Rect(0,0,bitmap.width,bitmap.height),paint)
                canvas.restore()
            }
            layer(GameLayout.Anchor.CENTER,0,960)
            val center=Screen.read(target)
            val scene=pack.identify(center,false).id
            if(scene in setOf("unknown","home","commission","menu")){
                panels.detect(center)?.let{return center to it}
            }
            if(scene !in setOf("unknown","home"))return center to scene
            layer(GameLayout.Anchor.LEFT,0,320)
            layer(GameLayout.Anchor.RIGHT,820,960)
            return Screen.read(target) to scene
        } finally { target.recycle() }
    }

    fun next(flow:BasicDaily,screen:Screen,scene:String):BasicDaily.Tap? {
        if(scene=="team_exit")return flow.confirmLeave()
        val v=detect(screen,scene) ?: return null
        val team=v.page in setOf("team","solo","grouped")
        val tap=flow.decide(scene in setOf("home","unknown"),team,v.leave,
            v.page=="solo",v.page=="solo",v.page=="shortcut",
            v.page in setOf("start_single","start_multi")) ?: return null
        return tap.copy(x=tap.x+v.left)
    }

    private fun menuStrokes(pixels:IntArray):Boolean {
        fun mean(y:Int):Int {
            var total=0
            for(x in 887..904){
                val rgb=pixels[y*960+x]
                total+=(rgb shr 16 and 255)+(rgb shr 8 and 255)+(rgb and 255)
            }
            return total/54
        }
        return listOf(14,22,30).all{mean(it)>=230} && mean(19)<200 && mean(27)<200
    }

    data class Detection(val page:String,val left:Int=0,val right:Int=0,val leave:Int?=null)
    fun detect(screen:Screen,scene:String):Detection? {
        val pixels=screen.pixels
        if(scene in setOf("start_single","start_multi")){
            val confirm=checks.getValue("confirm").any { boxes -> boxes.all{it.match(pixels,0,0)} }
            return if(confirm)Detection(scene) else null
        }
        if(scene !in setOf("home","unknown"))return null
        // Search independently for menu and handshake. Reject multiple plausible positions.
        fun offset(index:Int):Int? {
            val hits=(-72..72 step 2).filter { dx ->
                checks.getValue("hud").any { it[index].match(pixels,dx,0) }
            }
            if(hits.isEmpty() || hits.last()-hits.first()>(if(index==0)36 else 18) || hits.zipWithNext().any{it.second-it.first>2})return null
            return hits[hits.size/2]
        }
        // Damage numbers brighten the background. Require all three bright strokes,
        // two contrasting gaps and an independently matched left-hand control.
        val right=offset(0) ?: if(menuStrokes(pixels)) 0 else return null
        val dx=offset(1) ?: return null
        fun matches(name:String,dy:Int=0)=checks.getValue(name).any { boxes ->
            boxes.all { it.match(pixels,dx,dy) }
        }
        val team=matches("team")
        val leave=if(team) (290..610 step 2).filter { matches("leave",it-470) } else emptyList()
        if(leave.isNotEmpty() && leave.last()-leave.first()>10) return null
        val page=when {
            team && matches("solo") -> if(leave.isEmpty() && matches("assistant")) "solo" else "team"
            team && leave.isNotEmpty() -> "grouped"
            team -> "team"
            matches("execute") -> "shortcut"
            else -> "home"
        }
        return Detection(page,dx,right,if(page=="grouped")leave[leave.size/2] else null)
    }
}
