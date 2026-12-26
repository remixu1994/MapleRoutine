package cn.maple.maple_event_helper.solver

/** One session of the fixed board. The user's finger can temporarily replace
 * the white numerals with yellow ones; that is not a successful match. */
class RoundPlanner(private val solve: (IntArray, PlayTime) -> PlanResult = { b,t -> StarSolver.solve(b,t) }) {
    private var previous: IntArray? = null
    private var committed: IntArray? = null
    private var remaining = emptyList<Move>()
    var opening: PlanSummary? = null
        private set
    var forecast: PlanSummary? = null
        private set
    private var firstFrame: Long? = null
    private var endMs: Long? = null
    private var nextStart = 0L
    private var lastEstimate = 0L
    private var overhead = 0L
    private var samples = 0
    val current get() = remaining.firstOrNull()
    val ready get() = committed != null && previous.contentEquals(committed)

    fun clear() {
        opening = null
        forecast = null
        firstFrame = null
        endMs = null
        samples = 0
        committed = null
        previous = null
        remaining = emptyList()
    }

    fun update(board: IntArray, dragging: Boolean, now: Long = System.nanoTime()/1_000_000,
               speed: TraceSpeed? = null): Move? {
        if (dragging) {
            previous = null
            return current
        }
        if (firstFrame == null) firstFrame = now
        val old = committed
        if (!board.contentEquals(previous)) {
            previous = board
            // Do not flash a replacement line during a transient OCR miss.
            return current?.takeIf { m -> old != null && m.cells.all { board[it] == old[it] } }
        }
        if (board.contentEquals(old)) {
            val end = endMs
            if (end != null && now >= nextStart && now - lastEstimate >= 1000L) {
                val time = PlayTime((end - now).coerceAtLeast(0),speed,overhead)
                forecast = PlanResult(remaining,forecast!!.status).summarize(board,time)
                lastEstimate = now
            }
            return current
        }

        val first = current
        val followed = old != null && first != null && board.indices.all { i ->
            board[i] == (if (i in first.cells) 0 else old[i])
        }
        val initial = PlayTime.initial(board,speed)
        // A temporarily obscured digit can resolve before the first move.
        if (initial.availableMs != null && endMs == null) endMs = firstFrame!! + PlayTime.ROUND_MS
        if (old == null) overhead = initial.overheadMs
        if (followed && now > nextStart) {
            val drawing = speed?.let { it.holdMs + it.dragMs(first) } ?: 0L
            val observed = (now - nextStart - drawing).coerceAtLeast(0)
            val weight = (++samples).coerceAtMost(5)
            overhead = (overhead * weight + observed) / (weight + 1)
        }
        val preview = if (opening == null) PlanSummary.PREVIEW_MS else (nextStart-now).coerceAtLeast(0)
        val time = PlayTime(endMs?.let { (it - now - preview).coerceAtLeast(0) },speed,overhead)
        // A smaller residual board can be solvable within the search budget.
        val result = if (followed && forecast?.status != ClearStatus.LIMIT) {
            PlanResult(remaining.drop(1),forecast?.status ?: ClearStatus.LIMIT)
        } else {
            // The player took a different route or a hidden number became
            // readable. Keep any better feasible continuation of the old plan.
            val usable = remaining.filter { m -> m.cells.all { board[it] > 0 } &&
                m.cells.sumOf { board[it] } == 10 }
            val fresh = solve(board,time)
            StarSolver.choose(board,time,fresh.status,listOf(fresh.moves,usable))
        }
        remaining = result.moves
        nextStart = now + preview
        lastEstimate = nextStart
        forecast = result.summarize(board,time)
        if (opening == null && remaining.isNotEmpty()) {
            opening = forecast
        }
        committed = board
        return current
    }
}
