package cn.maple.maple_event_helper.mcp

import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

// Centers are in the right-aligned 960 x 432 reference frame. Never dispatch from this list.
internal data class MenuHit(val id: String, val x: Int, val y: Int, val toggle: String? = null)
internal data class MenuSample(val x: Int, val y: Int, val fixed: Boolean, val pattern: ByteArray)

internal class MenuIndex(raw: String) {
    private val samples = JSONObject(raw).let { data ->
        data.keys().asSequence().associateWith { key ->
            val b = data.getJSONObject(key)
            MenuSample(b.getInt("x"), b.getInt("y"), b.getBoolean("fixed"),
                Base64.decode(b.getString("pattern"), Base64.NO_WRAP))
        }
    }

    fun read(bitmap: Bitmap): List<MenuHit> {
        val width = (bitmap.width * 432.0 / bitmap.height).roundToInt()
        val small = Bitmap.createScaledBitmap(bitmap, width, 432, true)
        val pixels = IntArray(width * 432)
        try {
            small.getPixels(pixels, 0, width, 0, 0, width, 432)
        } finally {
            if (small !== bitmap) small.recycle()
        }
        return matchMenu(pixels, width, samples)
    }
}

internal fun matchMenu(rgb: IntArray, width: Int, samples: Map<String, MenuSample>): List<MenuHit> {
    val bins = IntArray(rgb.size)
    fun gray(i: Int): Int {
        val c = rgb[i]
        return ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) / 3
    }
    for (y in 0 until 431) for (x in width-370 until width-1) {
        val i = y*width+x
        bins[i] = (gray(i)+gray(i+1)+gray(i+width)+gray(i+width+1))/4
    }
    fun error(b: MenuSample, dx: Int, y: Int): Double {
        val w = if (b.fixed) 11 else 16
        val h = if (b.fixed) 11 else 22
        val x = width-960+b.x+dx-w
        var sum = 0
        var n = 0
        for (row in y-h until y+h step 2) {
            for (i in 0 until w) {
                sum += abs(bins[row*width+x+2*i] - (b.pattern[n++].toInt() and 255))
            }
            if (sum > 36*b.pattern.size) return 255.0
        }
        return sum.toDouble()/b.pattern.size
    }

    val anchors = listOf("menu.close","settings.open").map { samples.getValue(it) }
    val offsets = (-36..36).filter { dx -> anchors.all { error(it,dx,it.y) <= 34 } }
    if (offsets.isEmpty() || offsets.last()-offsets.first()>4) return emptyList()
    val dx = offsets.minBy { d -> anchors.sumOf { error(it,d,it.y) } }
    // The options panel overlays the list. Its switch can move independently.
    val options = samples.filterKeys { it.startsWith("menu.options.") }
    val toggle = "menu.options.group"
    if (options.size == 4 && options.all { (key,b) -> key == toggle || error(b,dx,b.y) <= 29 }) {
        val b = options.getValue(toggle)
        fun white(offset: Int): Int {
            val x = width-960+b.x+dx+offset
            var count = 0
            for (y in b.y-7..b.y+7) for (u in x-7..x+7) {
                if (gray(y*width+u)>215) count++
            }
            return count
        }
        val left = white(-11)
        val right = white(12)
        val state = when {
            right >= 55 && left < 15 -> "on"
            left >= 55 && right < 15 -> "off"
            else -> "unknown"
        }
        return options.map { (id,s) ->
            MenuHit(id,s.x+dx,s.y,if (id == toggle) state else null)
        }.sortedBy { it.y }
    }
    val entries = samples - options.keys
    // Slots are account-specific. Only the panel frame is used to align the search.
    val slots = entries.values.filter { it.fixed && it.x < 890 }.map { it.x }.distinct()
    val columns = samples.values.filterNot { it.fixed }.map { it.x }.distinct()
    val scores = Array(columns.size) { DoubleArray(352) }
    val errors = mutableMapOf<String,Double>()
    val hits = entries.mapNotNull { (key,b) ->
        var x = b.x
        var y = b.y
        if (b.fixed && b !in anchors) {
            val ranked = slots.map { error(b,dx+it-b.x,y) to it }.sortedBy { it.first }
            if (ranked[0].first > 36 || ranked[1].first < ranked[0].first+5) return@mapNotNull null
            x = ranked[0].second
        } else if (!b.fixed) {
            val range = 67..351
            var best = 24.0
            for ((index,col) in columns.withIndex()) {
                for (v in range) {
                    val score = error(b,dx+col-b.x,v)
                    scores[index][v] = score
                    if (score < best) {
                        best = score
                        x = col
                        y = v
                    }
                }
            }
            if (best > 23) return@mapNotNull null
            for ((index,col) in columns.withIndex()) {
                if (range.any { (col != x || abs(it-y)>4) && scores[index][it]<best+5 })
                    return@mapNotNull null
            }
        }
        errors[key] = error(b,dx+x-b.x,y)
        MenuHit(key,x+dx,y)
    }
    return hits.filter { a -> hits.none { b ->
        a.id != b.id && errors.getValue(b.id) < errors.getValue(a.id)+5 && abs(a.x-b.x)<16 && abs(a.y-b.y)<16
    } }.sortedWith(compareBy({ it.y }, { it.x }))
}
