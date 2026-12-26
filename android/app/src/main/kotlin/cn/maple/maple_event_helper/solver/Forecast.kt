package cn.maple.maple_event_helper.solver

enum class ClearStatus(val label: String) {
    FOUND("可清盘"), IMPOSSIBLE("无法清盘"), LIMIT("未找到清盘解"), UNKNOWN("识别不全")
}

// No clock estimate for a mid-round start. Never invent another 90 seconds.
data class PlayTime(val availableMs: Long?, val speed: TraceSpeed?, val overheadMs: Long) {
    fun duration(m: Move) = overheadMs + (speed?.let { it.holdMs + it.dragMs(m) } ?: 0L)

    companion object {
        const val ROUND_MS = 90_000L
        fun initial(board: IntArray, speed: TraceSpeed?) = PlayTime(
            if (board.all { it in 1..9 }) ROUND_MS - PlanSummary.PREVIEW_MS else null,
            speed, when (speed) {
                null -> 1500L // Manual: includes drawing the whole path.
                TraceSpeed.ORIGINAL -> 750L
                else -> 500L // Tap reaction, verification and confirmation.
            }
        )
    }
}

data class PlanResult(val moves: List<Move>, val status: ClearStatus) {
    fun summarize(board: IntArray, time: PlayTime): PlanSummary {
        val stars = board.count { it != 0 }
        val covered = moves.sumOf { it.cells.size }
        val clears = covers(board,moves)
        val duration = moves.sumOf { time.duration(it) }
        val bonus = if (clears && time.availableMs != null)
            ((time.availableMs - duration).coerceAtLeast(0) / 1000L).toInt() else null
        return PlanSummary(moves.sumOf { it.score }, moves.size, stars, covered, board.count { it < 0 },
            when {
                board.any { it < 0 } -> ClearStatus.UNKNOWN
                clears -> ClearStatus.FOUND
                status == ClearStatus.FOUND -> ClearStatus.LIMIT
                else -> status
            }, bonus, duration,
            time.availableMs != null && duration > time.availableMs)
    }

    companion object {
        fun covers(board: IntArray, moves: List<Move>): Boolean {
            if (moves.isEmpty() || board.any { it < 0 }) return false
            val remaining = board.copyOf()
            for (move in moves) {
                if (!TapGate.valid(move,remaining)) return false
                for (i in move.cells) remaining[i] = 0
            }
            return remaining.all { it == 0 }
        }
    }
}

// Keep opening identity stable so updated estimates never interrupt the next tap.
class PlanSummary(
    val points: Int, val steps: Int, val stars: Int, val covered: Int, val unknown: Int,
    val status: ClearStatus, val bonus: Int?, val durationMs: Long, val overtime: Boolean
) {
    val clears get() = stars > 0 && covered == stars && status == ClearStatus.FOUND
    val total get() = points + (bonus ?: 0)
    val label get() = status.label
    companion object { const val PREVIEW_MS = 1500L }
}
