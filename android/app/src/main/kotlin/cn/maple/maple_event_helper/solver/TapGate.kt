package cn.maple.maple_event_helper.solver

import cn.maple.maple_event_helper.vision.Grid
import kotlin.math.abs

/** A tap authorizes just the displayed route, never a queued or future one. */
class TapGate {
    class Target(val move: Move, val grid: Grid, val timestamp: Long)
    var pending: Target? = null
        private set

    fun request(target: Target, now: Long): Boolean {
        if (pending != null || now-target.timestamp !in 0L..500L) return false
        pending = Target(target.move,target.grid,now)
        return true
    }

    fun cancel() { pending = null }

    fun consume(current: Target?, now: Long): Boolean {
        val asked = pending ?: return false
        if (current != null && current.timestamp < asked.timestamp + FRESH_FRAME_MS) return false
        pending = null
        return current != null && current.move === asked.move && current.grid == asked.grid &&
            now-asked.timestamp in 0L..650L && now-current.timestamp in 0L..300L
    }

    companion object {
        const val FRESH_FRAME_MS = 35L

        fun valid(move: Move, board: IntArray): Boolean {
            val ids = move.cells
            if (board.size != SIZE || ids.size !in 2..10) return false
            var sum = 0
            for ((i,cell) in ids.withIndex()) {
                if (cell !in board.indices || board[cell] !in 1..9) return false
                for (j in 0 until i) if (ids[j] == cell) return false
                if (i > 0) {
                    val last = ids[i-1]
                    if (abs(last/COLS-cell/COLS)+abs(last%COLS-cell%COLS)!=1) return false
                }
                sum += board[cell]
            }
            return sum==10
        }
    }
}

