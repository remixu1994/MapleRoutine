package cn.maple.maple_event_helper.daily

import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min

const val GAME = "com.tencent.tmgp.maplem"
const val QQ = "com.tencent.mobileqq"

data class Point(val x:Int, val y:Int)
data class Scene(val id:String, val tap:Point? = null, val dx:Int=0, val dy:Int=0)

// Work at half the reference video resolution. No game frames are included in the pack.
class Screen(val pixels:IntArray) {
    companion object {
        fun read(src:Bitmap):Screen {
            val small=Bitmap.createScaledBitmap(src,960,432,true)
            val data=IntArray(960*432)
            small.getPixels(data,0,960,0,0,960,432)
            if (small!==src) small.recycle()
            return Screen(data)
        }
    }
    // Compact local visual signatures. Never include these in diagnostics.
    fun signature(x:Int,y:Int,w:Int,h:Int,cols:Int,rows:Int):String {
        val out=StringBuilder()
        for(j in 0 until rows) for(i in 0 until cols) {
            var l=0; var n=0
            for(v in y+j*h/rows until y+(j+1)*h/rows step 2)
                for(u in x+i*w/cols until x+(i+1)*w/cols step 2) {
                    val rgb=pixels[v/2*960+u/2]
                    l+=((rgb shr 16 and 255)+(rgb shr 8 and 255)+(rgb and 255))/3
                    n++
                }
            out.append("0123456789abcdef"[(l/n)/16])
        }
        return out.toString()
    }
}

class Descriptor(obj:JSONObject) {
    private val rect=obj.getJSONArray("rect")
    val x=rect.getInt(0)/2
    val y=rect.getInt(1)/2
    val w=rect.getInt(2)/2
    val h=rect.getInt(3)/2
    private val cols=min(40,w)
    private val rows=min(12,h)
    private val ref=Base64.decode(obj.getString("sample"),Base64.NO_WRAP)
    private val limit=obj.getInt("limit")
    private val color=obj.getInt("color")
    init {
        require(x>=0 && y>=0 && w in 6..480 && h in 6..200 && x+w<=960 && y+h<=432)
        require(limit in 1..42 && color in 1..60 && ref.size==3+cols*rows)
    }
    fun match(p:IntArray,dx:Int,dy:Int):Boolean {
        val left=x+dx/2
        val top=y+dy/2
        if (left<0 || top<0 || left+w>960 || top+h>432) return false
        var r=0;var g=0;var b=0;var k=3;var err=0
        for(j in 0 until rows) for(i in 0 until cols) {
            var sum=0;var count=0
            for(v in top+j*h/rows until top+(j+1)*h/rows) {
                for(u in left+i*w/cols until left+(i+1)*w/cols) {
                    val rgb=p[v*960+u]
                    val a=rgb shr 16 and 255;val c=rgb shr 8 and 255;val d=rgb and 255
                    r+=a;g+=c;b+=d;sum+=(a+c+d)/3;count++
                }
            }
            err+=abs(sum/count-(ref[k++].toInt() and 255))
            if(err>limit*cols*rows) return false
        }
        return abs(r/(w*h)-(ref[0].toInt() and 255))<=color &&
            abs(g/(w*h)-(ref[1].toInt() and 255))<=color &&
            abs(b/(w*h)-(ref[2].toInt() and 255))<=color
    }
}

// The pack can refine known controls, but cannot introduce arbitrary gestures or agreement buttons.
internal val targets=mapOf("completed" to Point(960,672),"exit_confirm" to Point(1136,672),
    "start_multi" to Point(1138,636),"start_single" to Point(1138,636),
    "daily" to Point(590,776),"settings" to Point(864,512),"menu" to Point(1788,796),
    "calendar" to Point(1654,73),"battle_report" to Point(1134,772),"offer" to Point(1554,44),
    "login" to Point(1060,682),"server" to Point(952,562),"home" to Point(117,392),
    "qq_card" to Point(324,664))
private val passive=setOf("qq_list","qq_grant","commission","progress","privacy")
class Pack(raw:String) {
    private val data=JSONObject(raw)
    val version=data.getInt("version")
    private data class Rule(val scene:Scene,val checks:List<Descriptor>)
    private val rules:List<Rule>
    init {
        require(data.getInt("schema")==1 && version>0 && data.getString("profile")=="redmi-20:9")
        val input=data.getJSONArray("rules")
        require(input.length() in 1..64)
        rules=List(input.length()) { i ->
            val o=input.getJSONObject(i)
            val id=o.getString("id")
            require(o.getString("scope")==if(id.startsWith("qq_")) "qq" else "game")
            val tap=targets[id]?.let { origin ->
                val a=o.getJSONArray("tap")
                Point(a.getInt(0),a.getInt(1)).also {
                    require(it.x in origin.x-22..origin.x+22 && it.y in origin.y-18..origin.y+18)
                }
            }
            require(tap!=null || id in passive)
            val checks=o.getJSONArray("checks")
            require(checks.length() in 2..5)
            Rule(Scene(id,tap),List(checks.length()){Descriptor(checks.getJSONObject(it))})
        }
        require(rules.map{it.scene.id}.containsAll(targets.keys+passive))
    }
    fun identify(screen:Screen,qq:Boolean):Scene {
        val p=screen.pixels
        for(rule in rules) {
            val s=rule.scene
            if(qq!=s.id.startsWith("qq_")) continue
            if(rule.checks.all{it.match(p,0,0)}) return s
        }
        if(qq) {
            // The floating QQ window can move. Look for the left edge of its white sheet.
            for(rule in rules.filter{it.scene.id.startsWith("qq_")}) {
                val list=rule.scene.id=="qq_list"
                for(y in 0 until 432 step 2) {
                    if(y !in 80..360) continue
                    val start=y*960
                    for(x in 1..705) {
                        if((p[start+x] and 255)<240 || (p[start+x-1] and 255)>=240) continue
                        val dx=x*2-74
                        val dy=y*2-(if(list) 446 else 400)
                        if(dx !in -70..1328 || dy !in -230..90) continue
                        if(rule.checks.all{it.match(p,dx,dy)}) return rule.scene.copy(dx=dx,dy=dy)
                    }
                }
            }
        }
        return Scene("unknown")
    }
}
