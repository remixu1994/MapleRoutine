package cn.maple.maple_event_helper.daily

import android.util.Base64
import org.json.JSONObject
import kotlin.math.abs

/** Match only the fixed labels, navigation and dialog controls of the centered panel. */
internal class PanelMatcher(source:JSONObject) {
    private class Patch(data:JSONObject){
        private val rect=data.getJSONArray("rect")
        private val x=rect.getInt(0)
        private val y=rect.getInt(1)
        private val w=rect.getInt(2)
        private val h=rect.getInt(3)
        private val ref=Base64.decode(data.getString("sample"),Base64.NO_WRAP)
        private val limit=data.getInt("limit")
        init {
            require(x>=0 && y>=0 && w>=16 && h>=8 && x+w<=960 && y+h<=432)
            require(limit in 1..32 && ref.size==128)
        }
        fun matches(p:IntArray):Boolean {
            var sum=0
            for(j in 0..7)for(i in 0..15){
                var n=0;var gray=0
                for(v in y+j*h/8 until y+(j+1)*h/8)
                    for(u in x+i*w/16 until x+(i+1)*w/16){
                        val rgb=p[v*960+u]
                        gray+=(77*(rgb shr 16 and 255)+150*(rgb shr 8 and 255)+29*(rgb and 255)) shr 8
                        n++
                    }
                sum+=abs(gray/n-(ref[j*16+i].toInt() and 255))
                if(sum>128*limit)return false
            }
            return true
        }
    }
    private val rules=source.keys().asSequence().associateWith { name ->
        val boxes=source.getJSONArray(name)
        require(boxes.length() in 2..6)
        List(boxes.length()){Patch(boxes.getJSONObject(it))}
    }
    fun detect(screen:Screen):String?=rules.keys.singleOrNull { key ->
        rules.getValue(key).all{it.matches(screen.pixels)}
    }
}
