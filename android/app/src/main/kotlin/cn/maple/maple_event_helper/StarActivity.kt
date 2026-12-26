package cn.maple.maple_event_helper

import android.content.Context
import cn.maple.maple_event_helper.solver.*
import cn.maple.maple_event_helper.vision.*

val Context.prefs get() = getSharedPreferences("star", Context.MODE_PRIVATE)
val Context.traceSpeed get() = TraceSpeed.fromId(prefs.getInt("speed", TraceSpeed.FAST.id))
val Context.activeSpeed get() = if (prefs.getBoolean("tapMode",false) && StarGestureService.active != null)
    traceSpeed else null

interface ActivityEngine {
    fun read(frame: Frame, grid: Grid?): Reading
    fun plan(board: IntArray, time: PlayTime): PlanResult
}

class StarActivity(context: Context) : ActivityEngine {
    private val reader = StarReader(
        context.assets.open("flutter_assets/assets/templates/stars.txt").bufferedReader().use { it.readLines() } +
            listOfNotNull(context.prefs.getString("nine",null))
    )
    override fun read(frame: Frame, grid: Grid?) = reader.read(frame,grid)
    override fun plan(board: IntArray, time: PlayTime) = StarSolver.solve(board,time)
}

fun Context.saveGrid(g: Grid, w: Int, h: Int) {
    prefs.edit().putString("grid",g.normalized(w,h).joinToString(","))
        .putFloat("ratio",w.toFloat()/h).apply()
}

fun Context.savedGrid(w: Int,h: Int): Grid? {
    if (kotlin.math.abs(w.toFloat()/h - prefs.getFloat("ratio",0f)) > .025f) return null
    return prefs.getString("grid",null)?.let {
        Grid.from(it.split(",").map(String::toDouble),w,h).takeIf { grid -> grid.valid(w,h) }
    }
}
