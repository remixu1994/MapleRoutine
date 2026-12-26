package cn.maple.maple_event_helper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import cn.maple.maple_event_helper.solver.Move
import cn.maple.maple_event_helper.vision.Grid

/** Bound only by Android after the user enables this service. No UI tree access. */
class StarGestureService : AccessibilityService() {
    companion object {
        var active: StarGestureService? = null
            private set
    }
    private var generation = 0
    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { generation++ }
    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }
    private fun disconnect() {
        generation++
        if (active === this) active = null
    }

    // One physical touch, split into a stationary press and a continuous drag.
    // A cancelled press is released at its own start instead of continuing.
    fun trace(grid: Grid, move: Move, valid: () -> Boolean, done: (Boolean) -> Unit) {
        val token = ++generation
        val speed = traceSpeed
        val cells = move.cells
        val first = cells.first()
        val path = Path().apply { moveTo(grid.xAt(first),grid.yAt(first)) }
        val down = GestureDescription.StrokeDescription(path,0L,speed.holdMs,true)
        fun send(stroke: GestureDescription.StrokeDescription, result: (Boolean) -> Unit) {
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val callback = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = result(true)
                override fun onCancelled(gestureDescription: GestureDescription?) = result(false)
            }
            if (!runCatching { dispatchGesture(gesture,callback,null) }.getOrDefault(false)) result(false)
        }
        send(down) { pressed ->
            if (!pressed) {
                done(false)
            } else {
                val proceed = active === this && token == generation && valid()
                if (proceed) {
                    for (i in 1 until cells.size) {
                        path.lineTo(grid.xAt(cells[i]),grid.yAt(cells[i]))
                    }
                }
                val duration = if (proceed) speed.dragMs(move) else 30L
                val drag = down.continueStroke(path,0L,duration,false)
                send(drag) { finished -> done(proceed && finished) }
            }
        }
    }
}
