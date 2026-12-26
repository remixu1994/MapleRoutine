package cn.maple.maple_event_helper.solver

/** Search for a witness when the score-optimizing beam did not find one.
 * A failed search is a proof only when both enumeration and DFS finished. */
internal fun exactCover(board: IntArray, moves: List<Move>, enumerated: Boolean, deadline: Long): PlanResult {
    if (board.any { it < 0 }) return PlanResult(emptyList(), ClearStatus.UNKNOWN)
    if (board.sum() % 10 != 0) return PlanResult(emptyList(), ClearStatus.IMPOSSIBLE)
    val rows = Array(SIZE) { ArrayList<Int>() }
    for ((index, m) in moves.withIndex()) for (cell in m.cells) rows[cell].add(index)
    val counts = IntArray(SIZE) { rows[it].size }
    val taken = BooleanArray(SIZE) { board[it] == 0 }
    val conflicts = IntArray(moves.size)
    val path = ArrayList<Move>()
    var expired = false

    // Disable intersecting paths once, even if they share several cells.
    fun mark(m: Move, take: Boolean) {
        for (cell in m.cells) {
            taken[cell] = take
            for (id in rows[cell]) {
                if (take) {
                    if (conflicts[id]++ == 0) for (i in moves[id].cells) counts[i]--
                } else {
                    if (--conflicts[id] == 0) for (i in moves[id].cells) counts[i]++
                }
            }
        }
    }

    fun search(): Boolean {
        if (System.nanoTime() >= deadline) {
            expired = true
            return false
        }
        var next = -1
        for (i in board.indices) if (!taken[i]) {
            if (counts[i] == 0) return false
            if (next < 0 || counts[i] < counts[next]) next = i
        }
        if (next == -1) return path.isNotEmpty()
        for (id in rows[next]) if (conflicts[id] == 0) {
            val m = moves[id]
            path.add(m)
            mark(m,true)
            if (search()) return true
            mark(m,false)
            path.removeAt(path.lastIndex)
            if (expired) return false
        }
        return false
    }
    return when {
        search() -> PlanResult(path,ClearStatus.FOUND)
        expired || !enumerated -> PlanResult(emptyList(),ClearStatus.LIMIT)
        else -> PlanResult(emptyList(),ClearStatus.IMPOSSIBLE)
    }
}
