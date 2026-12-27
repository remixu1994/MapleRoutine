package cn.maple.maple_event_helper.mcp

import android.content.Context
import android.graphics.Bitmap
import cn.maple.maple_event_helper.daily.*
import org.json.JSONObject

internal data class WorldView(val page:String,val left:Int=0,val right:Int=0,val leave:Int?=null,val visible:List<MenuHit> = emptyList())

internal class GameWorld(private val ctx:Context) {
    private fun asset(file:String)=ctx.assets.open("flutter_assets/assets/daily/$file.json").bufferedReader().use{it.readText()}
    private val model=JSONObject(asset("ui_map"))
    private val basic=asset("basic")
    private val panelNames=JSONObject(basic).getJSONObject("panels").keys().asSequence().toSet()
    private val menu = MenuIndex(asset("menu"))
    private val vision=BasicVision(basic)
    private val controls=model.getJSONArray("controls").let { a ->
        List(a.length()){a.getJSONObject(it)}.associateBy { it.getString("id") }
    }
    private val pages=model.getJSONObject("pages")
    val version=model.getInt("version")
    fun catalogue()=model.toString()

    fun observe(bitmap:Bitmap,pack:Pack):WorldView {
        val layout=GameLayout(bitmap.width,bitmap.height)
        if(!layout.supported)return WorldView("unsupported")
        val (screen,id)=vision.read(bitmap,layout,pack)
        if (id in setOf("unknown", "home", "menu")) {
            val hits = menu.read(bitmap)
            if (hits.isNotEmpty()) {
                val page = if (hits.any { it.toggle != null }) "menu_options" else "menu"
                return WorldView(page, visible=hits)
            }
        }
        if(id !in setOf("unknown","home","start_multi","start_single"))
            return WorldView(if(id in safeScenes || id in panelNames)id else "protected")
        val v=vision.detect(screen,id) ?: return WorldView("unknown")
        return WorldView(v.page,v.left,v.right,v.leave)
    }
    fun describe(view:WorldView,w:Int,h:Int,prior:String?,control:Boolean):Map<String,Any>{
        val buttons=controls.keys.filter { point(view,it,w,h,prior)!=null }
        val layout = GameLayout(w,h)
        val visible = view.visible.map { hit ->
            val meta = controls.getValue(hit.id).getJSONObject("menu")
            mapOf("id" to hit.id, "label" to meta.getString("label"),
                "sample_section" to meta.getString("sample_section"), "scrollable" to meta.getBoolean("scrollable"),
                "center" to listOf(layout.x(GameLayout.Anchor.RIGHT,hit.x*2),layout.y(hit.y*2)))
        }
        // Landmarks are reference text only, never gesture targets.
        val guide = controls.values.singleOrNull { b ->
            val targets = b.getJSONArray("to")
            b.optJSONObject("guide")?.optBoolean("verified") == true &&
                (0 until targets.length()).any { targets.getString(it) == view.page }
        }?.let { b ->
            val info = b.getJSONObject("guide")
            val labels = info.getJSONArray("landmarks")
            mapOf("entry_id" to b.getString("id"), "purpose" to info.getString("purpose"),
                "landmarks" to List(labels.length()) { labels.getString(it) },
                "caution" to info.getString("caution"), "back" to info.getString("back"))
        }
        return mapOf("page_guide" to (guide ?: emptyMap<String,Any>()),
            "menu_grouping" to (view.visible.firstNotNullOfOrNull { it.toggle } ?: "unknown"),
            "visible_controls" to visible, "model_version" to version,"scene" to view.page,
            "label" to pages.optString(view.page,view.page),"width" to w,"height" to h,
            "buttons" to buttons.map{ id->mapOf("id" to id,"title" to controls.getValue(id).getString("title"),
                "expected" to controls.getValue(id).getJSONArray("to").let{a->List(a.length()){a.getString(it)}}) },
            "actionable" to (control && buttons.isNotEmpty()),"read_only" to !control)
    }
    fun point(view:WorldView,id:String,w:Int,h:Int,prior:String?):Point? {
        val button=controls[id] ?: return null
        if(!button.optBoolean("remote"))return null
        val from=button.getJSONArray("from")
        if((0 until from.length()).none{from.getString(it)==view.page})return null
        if(!worldAllowed(view.page,id,prior))return null
        val pos=button.getJSONArray("point")
        val layout=GameLayout(w,h)
        val anchor=GameLayout.Anchor.valueOf(button.getString("anchor").uppercase())
        val dx=when(anchor){GameLayout.Anchor.LEFT->view.left;GameLayout.Anchor.RIGHT->view.right;else->0}
        val x=layout.x(anchor,pos.getInt(0)+dx)
        val y=layout.y(if(id=="team.leave")view.leave ?: return null else pos.getInt(1))
        return Point(x,y).takeIf { layout.supported && x in 1 until w && y in 1 until h }
    }
}
