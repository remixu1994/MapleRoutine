package cn.maple.maple_event_helper.vision

import cn.maple.maple_event_helper.solver.*
import kotlin.math.*

data class Grid(val x: Float, val y: Float, val dx: Float, val dy: Float) {
    fun xAt(i: Int) = x + (i % COLS) * dx
    fun yAt(i: Int) = y + (i / COLS) * dy
    fun normalized(w: Int, h: Int) = listOf(x / w, y / h, dx / w, dy / h).map { it.toDouble() }
    fun valid(w: Int, h: Int) = dx > 12 && dy > 12 && x >= dx * .2 && y >= dy * .2 &&
        xAt(SIZE - 1) < w - dx * .2 && yAt(SIZE - 1) < h - dy * .2

    companion object {
        fun from(v: List<Number>, w: Int, h: Int) =
            Grid(v[0].toFloat()*w, v[1].toFloat()*h, v[2].toFloat()*w, v[3].toFloat()*h)
        fun estimate(w: Int, h: Int): Grid {
            val s = min(h / 1200f, w / 2134f)
            return Grid(w/2f - 959*s, h/2f - 466*s, 110*s, 110*s)
        }
    }
}

class Frame @JvmOverloads constructor(val w: Int, val h: Int, val pixels: IntArray, val stride: Int = w,
                                    private val rgba: Boolean = false) {
    // Android RGBA bytes become ABGR words on little-endian reads. Convert
    // only sampled pixels, so native-size capture need not transform every pixel.
    fun rgb(x: Int, y: Int): Int {
        val c = pixels[y * stride + x]
        return if (!rgba) c else (c and 0xff00) or ((c and 255) shl 16) or ((c ushr 16) and 255)
    }
    fun swapRedBlue() = Frame(w,h,pixels,stride,!rgba)
    fun isBlack(): Boolean {
        for (row in 1..7) for (col in 1..15) {
            if (rgb(col*w/16,row*h/8) and 0xf8f8f8 != 0) return false
        }
        return true
    }
    fun white(c: Int): Boolean {
        val r = (c shr 16) and 255
        val g = (c shr 8) and 255
        val b = c and 255
        return r > 150 && g > 145 && b > 180 && b >= r - 5 && g < r + 18
    }
    // Search for the periodic peaks of pale numeral ink near the expected grid.
    // Keep the screenshot-derived spacing when only a few digits remain.
    fun locate(): Grid {
        val base = Grid.estimate(w,h)
        if (!base.valid(w,h)) return base
        val xs = IntArray(w)
        val ys = IntArray(h)
        val step = max(1, (base.dx / 40).toInt())
        for (y in 0 until h step step) {
            for (x in max(0,(base.x-base.dx).toInt()) until min(w,(base.x+13*base.dx).toInt()) step step) {
                if (y < base.y + 9.30*base.dy && y > base.y - .30*base.dy && white(rgb(x,y))) {
                    xs[x]++
                    ys[y]++
                }
            }
        }
        fun fit(hist: IntArray, origin: Float, count: Int, width: Float): Pair<Float,Float> {
            val pref = IntArray(hist.size+1)
            for (i in hist.indices) pref[i+1] = pref[i] + hist[i]
            fun mass(x: Float, r: Float): Int {
                val a = (x-r).roundToInt().coerceIn(0,hist.size)
                val b = (x+r).roundToInt().coerceIn(0,hist.size)
                return pref[b]-pref[a]
            }
            var best = 0.0
            var answer = origin to base.dx
            for (zoom in -12..12) for (offset in -30..30) {
                val d = base.dx * (1 + zoom * .003f)
                val p = origin + base.dx * offset * .012f - (count - 1) * (d-base.dx)/2
                var reward = 0.0
                for (i in 0 until count) {
                    val x = p + i*d
                    reward += mass(x,width*d) + .25*mass(x,.05f*d) - (if (i+1 < count) .6*mass(x+d/2, width*d) else 0.0)
                }
                reward *= 1 - .004 * abs(zoom) - .003 * abs(offset)
                if (reward > best) {
                    best = reward
                    answer = p to d
                }
            }
            return answer
        }
        val (x,dx) = fit(xs,base.x,COLS,.11f)
        val (y,dy) = fit(ys,base.y,ROWS,.15f)
        return Grid(x,y,dx,dy).takeIf { it.valid(w,h) } ?: base
    }

    fun purpleSamples(g: Grid): Int {
        if (!g.valid(w,h)) return 0
        var purple = 0
        for (i in 0 until SIZE) {
            // The gaps remain purple even when every star has been lit.
            if (i % COLS == COLS-1 || i / COLS == ROWS-1) continue
            val c = rgb((g.xAt(i) + g.dx * .5f).roundToInt(), (g.yAt(i) + g.dy * .5f).roundToInt())
            val r = (c shr 16) and 255
            val green = (c shr 8) and 255
            val b = c and 255
            if (b > green + 26 && b > r + 20 && b > 62) purple++
        }
        return purple
    }

    fun purpleBoard(g: Grid) = purpleSamples(g) >= 80

    // A centered projection can be letterboxed after a rotation or resize.
    // Use only actual black borders, never trim the dark game background.
    fun insetGrid(): Grid? {
        fun edge(length: Int, reverse: Boolean, vertical: Boolean): Int {
            for (offset in 0 until length/4) {
                val p = if (reverse) length - 1 - offset else offset
                var hits = 0
                for (i in 1..15) {
                    val c = if (vertical) rgb(i*w/16,p) else rgb(p,i*h/16)
                    if (c and 0xf8f8f8 != 0 && ++hits >= 3) return offset
                }
            }
            return 0
        }
        val top = edge(h,false,true)
        val bottom = edge(h,true,true)
        val left = edge(w,false,false)
        val right = edge(w,true,false)
        if (top+bottom+left+right < 4) return null
        val g = Grid.estimate(w-left-right,h-top-bottom)
        return g.copy(x=g.x+left,y=g.y+top)
    }

    fun glyph(g: Grid, index: Int, adaptive: Boolean = false): IntArray {
        val x = g.xAt(index)
        val y = g.yAt(index)
        val sampleX = IntArray(31) { (x + (it-15)*g.dx/110).roundToInt().coerceIn(0,w-1) }
        // Green-channel contrast survives warm filters, grayscale and RGB/BGR
        // differences. Use local contrast only when the normal color test fails.
        var threshold = 0
        if (adaptive) {
            var dark = 255
            var light = 0
            for (row in -20..20 step 2) {
                val py = (y + row*g.dy/110).roundToInt().coerceIn(0,h-1)
                for (col in 0..30 step 2) {
                    val v = (rgb(sampleX[col],py) ushr 8) and 255
                    dark = min(dark,v)
                    light = max(light,v)
                }
            }
            if (light-dark < 42) return IntArray(41)
            threshold = dark + (light-dark)*63/100
        }
        return IntArray(41) { row ->
            val py = (y + (row-20)*g.dy/110).roundToInt().coerceIn(0,h-1)
            var bits = 0
            for (col in sampleX.indices) {
                val c = rgb(sampleX[col],py)
                val ink = if (adaptive) ((c ushr 8) and 255) >= threshold else white(c)
                if (ink) bits = bits or (1 shl col)
            }
            bits
        }
    }
}

data class Reading(val grid: Grid, val board: IntArray, val blocked: Boolean, val visible: Boolean,
                   val dragging: Boolean = false, val mode: String = "常规")

class StarReader(lines: List<String>) {
    private val templates = lines.map { line ->
        line.trim().split(" ").map { it.toInt(16) }.toIntArray()
    }
    private val sizes = templates.map { rows -> rows.sumOf { it.countOneBits() } }

    private fun identify(rows: IntArray): Int {
        val ink = rows.sumOf { it.countOneBits() }
        if (ink !in 110..660) return -1
        var best = 0.0
        var second = 0.0
        var label = -1
        for ((idx, ref) in templates.withIndex()) {
            val total = ink + sizes[idx]
            if (min(ink,sizes[idx]) * 2 < total*.7) continue
            var overlap = 0
            for (oy in -2..2) for (ox in -2..2) {
                var count = 0
                for (y in max(0,-oy) until min(41,41-oy)) {
                    val sample = if (ox < 0) rows[y] ushr -ox else rows[y] shl ox
                    count += (sample and ref[y+oy]).countOneBits()
                }
                overlap = max(overlap, count)
            }
            val match = overlap * 2.0 / total
            if (match > best) {
                second = best
                best = match
                label = idx + 1
            } else second = max(second,match)
        }
        return if (best >= .81 && best-second >= .035) label else -1
    }

    private enum class Appearance { NUMBER, LIT, SELECTED }

    private fun appearance(frame: Frame, g: Grid, i: Int): Appearance {
        // Sample inside the hint rings. A selected star has yellow ink on
        // dark blue, while a completed star has a solid green, red or yellow fill.
        var lit = 0
        var yellow = 0
        var bright = 0
        for (dy in -4..4) for (dx in -4..4) {
            val c = frame.rgb((g.xAt(i)+dx*g.dx*.04f).roundToInt(),
                (g.yAt(i)+dy*g.dy*.04f).roundToInt())
            val r = c shr 16 and 255
            val v = c shr 8 and 255
            val b = c and 255
            if ((v>168 && v>r+20 && v>b+32) || (r>190 && r>v+38 && r>b+55)) lit++
            if (r>158 && v>138) bright++
            if (r>164 && v>145 && v>b+32 && r>=v-10) yellow++
        }
        return when {
            lit >= 22 || (bright >= 61 && yellow >= 14) -> Appearance.LIT
            yellow >= 4 -> Appearance.SELECTED
            else -> Appearance.NUMBER
        }
    }

    private fun isBlocked(frame: Frame): Boolean {
        var gold = 0
        var brown = 0
        for (y in 34..66) for (x in 45..55) {
            val c = frame.rgb(x*frame.w/100,y*frame.h/100)
            val r = c shr 16 and 255
            val v = c shr 8 and 255
            val b = c and 255
            if (r>192 && v>110 && b<155) gold++
            if (r in 65..174 && r>v+32 && v<90 && b<64) brown++
        }
        // The purple start banner also hides numbers for about two seconds.
        var magenta = 0
        for (y in 43..56) for (x in 24..48) {
            val c = frame.rgb(x*frame.w/100,y*frame.h/100)
            if ((c shr 16 and 255)>110 && (c shr 8 and 255)<65 && (c and 255)>185) magenta++
        }
        return (gold > 22 && brown >= 3) || magenta > 12
    }

    private fun readAt(frame: Frame, g: Grid, blocked: Boolean, adaptive: Boolean = false): Reading {
        if (!g.valid(frame.w,frame.h) || (!adaptive && !frame.purpleBoard(g)))
            return Reading(g,IntArray(SIZE) { -1 },false,false)
        var dragging = false
        val board = IntArray(SIZE) { i ->
            if (blocked && abs(g.xAt(i)-frame.w/2) < g.dx*.52 &&
                abs(g.yAt(i)-frame.h/2) < g.dy*1.45) -1
            else when (appearance(frame,g,i)) {
                Appearance.LIT -> 0
                Appearance.SELECTED -> { dragging = true; -1 }
                // A missed glyph is not evidence that the game lit this cell.
                Appearance.NUMBER -> identify(frame.glyph(g,i,adaptive))
            }
        }
        if (!adaptive) return Reading(g,board,blocked,true,dragging)
        // Do not enable a board on text, a dialog or a plain tinted screen.
        var digits = 0
        var rows = 0
        var cols = 0
        for (i in board.indices) if (board[i]>0) {
            digits++
            rows = rows or (1 shl (i/COLS))
            cols = cols or (1 shl (i%COLS))
        }
        val confident = digits >= 16 && rows.countOneBits() >= 4 && cols.countOneBits() >= 5
        return Reading(g,board,blocked,confident,dragging,"数字")
    }

    fun read(frame: Frame, fixed: Grid? = null): Reading {
        val base = Grid.estimate(frame.w,frame.h)
        val inset = frame.insetGrid()
        val anchor = fixed ?: inset ?: base
        val swapped = frame.purpleSamples(anchor) < 24 && frame.swapRedBlue().purpleBoard(anchor)
        val image = if (swapped) frame.swapRedBlue() else frame
        val blocked = isBlocked(image)
        var best = readAt(image,fixed ?: inset ?: image.locate(),blocked)
        fun result() = if (swapped) best.copy(mode="色序") else best
        // Keep the fast path for good calibrations. Never realign to an animation.
        // A misplaced sample on the gold border can look like a held star.
        // Do not freeze an invalid grid before checking the actual content bounds.
        fun settled() = best.visible && (best.blocked || -1 !in best.board ||
            (best.dragging && (inset == null || best.grid == inset || best.board.count { it>0 } >= 12)))
        if (settled()) return result()

        val tried = mutableSetOf(best.grid)
        var count = best.board.count { it > 0 }
        fun consider(grid: Grid, adaptive: Boolean = false) {
            if (!adaptive && !tried.add(grid)) return
            val r = readAt(image,grid,blocked,adaptive)
            if (!r.visible) return
            val digits = r.board.count { it > 0 }
            // Rank whole frames, never patch individual cells from a stale grid.
            if (!best.visible || digits > count) {
                best = r
                count = digits
            }
        }
        inset?.let { consider(it) }
        if (settled()) return result()
        consider(base)
        if (settled()) return result()
        consider(base.copy(x=base.x+.012f*base.dx,y=base.y-.012f*base.dy))
        if (settled()) return result()
        // Bright completed stars can bias the histogram. Only pay for full
        // re-location when acquiring the grid or missing several numerals.
        if ((fixed != null || inset != null) && (!best.visible || count < 2 || best.board.count { it < 0 } >= 3)) {
            consider(image.locate())
        }
        if (!settled() && (!best.visible || count < 12 || best.board.count { it < 0 } >= 5)) {
            for (candidate in tried) {
                consider(candidate,true)
                if (settled()) break
            }
        }
        return result()
    }
}
