package cn.maple.maple_event_helper.solver

const val ROWS = 10
const val COLS = 13
const val SIZE = ROWS * COLS

data class Move(val cells: IntArray) {
    val score = cells.size + when (cells.size) {
        2 -> 0
        3, 4 -> 1
        5, 6 -> 2
        else -> cells.size - 4
    }
    val turns = (2 until cells.size).count {
        cells[it] - cells[it - 1] != cells[it - 1] - cells[it - 2]
    }
    // Relative gesture cost, including one press/release and slower corners.
    val effort = 8 + 2 * cells.size + 6 * turns
}

object StarSolver {
    private val neighbors = Array(SIZE) { i ->
        buildList {
            if (i % COLS != 0) add(i - 1)
            if (i % COLS != COLS - 1) add(i + 1)
            if (i >= COLS) add(i - COLS)
            if (i < SIZE - COLS) add(i + COLS)
        }.toIntArray()
    }

    // Equivalent routes remove the same cells. Keep the easiest direction changes.
    fun moves(board: IntArray, deadline: Long = Long.MAX_VALUE) = enumerate(board,deadline).first

    private fun enumerate(board: IntArray, deadline: Long): Pair<List<Move>,Boolean> {
        require(board.size == SIZE)
        val path = IntArray(10)
        val used = BooleanArray(SIZE)
        val found = mutableMapOf<List<Int>, Move>()
        var nodes = 0
        var expired = false
        fun visit(i: Int, depth: Int, total: Int) {
            if (expired || used[i] || board[i] !in 1..9) return
            if (++nodes % 256 == 0 && (System.nanoTime() >= deadline || found.size >= 4096)) {
                expired = true
                return
            }
            val sum = total + board[i]
            if (sum > 10) return
            path[depth] = i
            if (sum == 10) {
                if (i > path[0]) {
                    val move = Move(path.copyOf(depth + 1))
                    val key = move.cells.sorted()
                    if (move.turns < (found[key]?.turns ?: Int.MAX_VALUE)) found[key] = move
                }
            } else if (depth < 9) {
                used[i] = true
                for (j in neighbors[i]) visit(j, depth + 1, sum)
                used[i] = false
            }
        }
        for (i in board.indices) visit(i, 0, 0)
        return found.values.toList() to !expired
    }

    // Sweep the short dimension first. A move spans at most 9 columns, so its
    // occupancy relative to the current cell fits in two 64-bit words.
    private data class Mask(val lo: Long, val hi: Long) {
        fun shifted() = Mask((lo ushr 1) or (hi shl 63), hi ushr 1)
        fun intersects(b: Mask) = (lo and b.lo) != 0L || (hi and b.hi) != 0L
        fun union(b: Mask) = Mask(lo or b.lo, hi or b.hi)
    }
    private data class Choice(val mask: Mask, val move: Move)
    private class State(val pending: Mask, val score: Int, val cost: Int,
                        val parent: State?, val last: Move?) {
        // Only used when pruning. Stars reserved beyond the frontier cannot
        // score twice. Never discount the score of a finished combination.
        val rank = score * 100 - (pending.lo.countOneBits()+pending.hi.countOneBits()) * 119
    }
    private val priority = compareByDescending<State> { it.rank }.thenBy { it.cost }

    private fun sweep(options: List<Move>, reverse: Boolean, width: Int, deadline: Long,
                      cover: IntArray? = null): List<Move> {
        val choices = Array(SIZE) { mutableListOf<Choice>() }
        val lastStart = IntArray(SIZE) { -1 }
        fun position(i: Int): Int {
            val offset = (i % COLS) * ROWS + i / COLS
            return if (reverse) SIZE - 1 - offset else offset
        }
        for (m in options) {
            val first = m.cells.minOf { position(it) }
            var lo = 0L
            var hi = 0L
            for (i in m.cells) {
                if (cover != null) lastStart[i] = maxOf(lastStart[i],first)
                val bit = position(i) - first
                if (bit < 64) lo = lo or (1L shl bit) else hi = hi or (1L shl (bit-64))
            }
            choices[first].add(Choice(Mask(lo,hi),m))
        }
        // If the final possible start for a future star has passed, a clear
        // requires it to be reserved already. Prune before limiting beam width.
        val dueLo = LongArray(SIZE)
        val dueHi = LongArray(SIZE)
        if (cover != null) for (i in cover.indices) if (cover[i] > 0) {
            val start = lastStart[i]
            if (start < 0) return emptyList()
            val bit = position(i)-start
            if (bit < 64) dueLo[start] = dueLo[start] or (1L shl bit)
            else dueHi[start] = dueHi[start] or (1L shl (bit-64))
        }
        var states = listOf(State(Mask(0,0),0,0,null,null))
        var limit = width
        for (at in 0 until SIZE) {
            if (System.nanoTime() >= deadline) {
                if (cover != null) return emptyList()
                limit = 12
            }
            val offset = if (reverse) SIZE - 1 - at else at
            val mandatory = cover != null && cover[(offset % ROWS)*COLS + offset / ROWS] > 0
            val next = HashMap<Mask,State>(states.size*2)
            for (s in states) {
                fun offer(mask: Mask, move: Move?) {
                    if ((mask.lo and dueLo[at]) != dueLo[at] ||
                        (mask.hi and dueHi[at]) != dueHi[at]) return
                    val key = mask.shifted()
                    val score = s.score + (move?.score ?: 0)
                    val cost = s.cost + (move?.effort ?: 0)
                    val old = next[key]
                    if (old == null || score > old.score || score == old.score && cost < old.cost) {
                        // Skip nodes never need to be kept in the backtrace.
                        next[key] = if (move == null) State(key,score,cost,s.parent,s.last)
                            else State(key,score,cost,s,move)
                    }
                }
                // Leaving a cell unused is essential: forcing a legal long path
                // can prevent several disjoint paths with a larger combined score.
                if (!mandatory || s.pending.lo and 1L != 0L) offer(s.pending,null)
                if (s.pending.lo and 1L == 0L) {
                    for (c in choices[at]) {
                        if (!s.pending.intersects(c.mask)) offer(s.pending.union(c.mask),c.move)
                    }
                }
            }
            if (next.isEmpty()) return emptyList()
            states = if (next.size > limit) next.values.sortedWith(priority).take(limit)
                else next.values.toList()
        }
        return generateSequence(states.single()) { it.parent }.mapNotNull { it.last }.toList()
    }

    fun plan(board: IntArray, budgetMs: Long = 180) =
        solve(board,PlayTime.initial(board,null),budgetMs).moves

    fun solve(board: IntArray, time: PlayTime, budgetMs: Long = 180): PlanResult {
        val start = System.nanoTime()
        val (options, complete) = enumerate(board, start + budgetMs.coerceAtLeast(40) * 250_000)
        val deadline = start + budgetMs * 1_000_000
        if (options.isEmpty()) return exactCover(board,options,complete,deadline)
        // Give the column sweep the first pass as in 1.2.1. Only spend time
        // on exact-cover backtracking when the sweep did not find a clear.
        val candidates = mutableListOf<List<Move>>()
        var status = ClearStatus.FOUND
        if (board.none { it < 0 } && board.sum() % 10 == 0) {
            candidates.add(sweep(options,false,2048,start + budgetMs * 550_000,board))
        }
        if (candidates.firstOrNull().isNullOrEmpty()) {
            val witness = exactCover(board,options,complete,start + budgetMs * 700_000)
            status = witness.status
            candidates.add(witness.moves)
        }
        if (status == ClearStatus.FOUND || status == ClearStatus.LIMIT) {
            val stop = if (status == ClearStatus.FOUND) deadline else start + budgetMs * 820_000
            if (System.nanoTime() < stop) candidates.add(sweep(options,true,2048,stop,board))
        }
        val clearFound = candidates.any { PlanResult.covers(board,it) }
        if (!clearFound) {
            candidates.add(sweep(options,false,192,deadline))
        }
        if (!clearFound && System.nanoTime() - start < budgetMs * 750_000) {
            candidates.add(sweep(options,true,192,deadline))
        }
        return choose(board,time,status,candidates.map { order(it) })
    }

    // Clear first, even when the bonus is unknown or zero.
    internal fun choose(board: IntArray, time: PlayTime, status: ClearStatus,
                        plans: List<List<Move>>): PlanResult {
        val (moves, summary) = plans.map { it to PlanResult(it,status).summarize(board,time) }
            .maxWith(compareBy<Pair<List<Move>,PlanSummary>> { it.second.clears }
                .thenBy { it.second.clears && !it.second.overtime }
                .thenBy { it.second.total }
                .thenBy { -it.second.durationMs }
                .thenBy { -it.first.sumOf { m -> m.effort } })
        return PlanResult(moves,summary.status)
    }

    // Optimize score before ordering. Within each starting column pick the
    // nearest remaining endpoint, without ever reversing a left-to-right drag.
    private fun order(plan: List<Move>): List<Move> {
        val pool = plan.map { move ->
            if (move.cells.first()%COLS > move.cells.last()%COLS)
                Move(move.cells.reversedArray()) else move
        }.toMutableList()
        val ordered = ArrayList<Move>()
        var row = 0
        fun distance(i: Int) = kotlin.math.abs(i/COLS-row)
        fun vertical(m: Move) = m.cells.first()%COLS == m.cells.last()%COLS
        val priority = compareBy<Move> { it.cells.first()%COLS }
            .thenBy { if (vertical(it)) minOf(distance(it.cells.first()),distance(it.cells.last()))
                      else distance(it.cells.first()) }
            .thenByDescending { it.score.toDouble()/it.effort }
        while (pool.isNotEmpty()) {
            val next = pool.minWith(priority)
            pool.remove(next)
            val move = if (vertical(next) && distance(next.cells.last()) < distance(next.cells.first()))
                Move(next.cells.reversedArray()) else next
            ordered.add(move)
            row = move.cells.last()/COLS
        }
        return ordered
    }

    fun best(board: IntArray, budgetMs: Long = 180) = plan(board,budgetMs).firstOrNull()
}
