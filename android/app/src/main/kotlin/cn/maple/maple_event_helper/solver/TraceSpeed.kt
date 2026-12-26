package cn.maple.maple_event_helper.solver

enum class TraceSpeed(
    val id: Int,
    val holdMs: Long,
    private val stepMs: Long,
    private val turnMs: Long,
    val checkIntervalMs: Long?
) {
    ORIGINAL(0, 320, 135, 35, null),
    FAST(1, 180, 80, 20, 50),
    TURBO(2, 120, 60, 15, 40);

    fun dragMs(move: Move) = stepMs * (move.cells.size - 1) + turnMs * move.turns

    companion object {
        fun fromId(id: Int) = entries.firstOrNull { it.id == id } ?: FAST
    }
}

/** Called only on the capture worker. Accelerate checks around a tap or release,
 * then return to the configured idle cadence even if recognition fails. */
class FramePacer {
    private var next = 0L
    private var burstUntil = 0L
    private var interval = 0L

    fun request(speed: TraceSpeed, earliest: Long) {
        interval = speed.checkIntervalMs ?: return
        next = earliest
        burstUntil = earliest + 350L
    }

    fun accept(now: Long, hz: Int): Boolean {
        if (now < next) return false
        val idle = 1000L / hz
        next = now + if (now < burstUntil) minOf(idle, interval) else idle
        return true
    }
}
