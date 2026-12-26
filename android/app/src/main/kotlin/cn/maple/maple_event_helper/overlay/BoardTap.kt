package cn.maple.maple_event_helper.overlay

import android.content.Context
import android.os.SystemClock
import android.view.*
import android.widget.Toast
import cn.maple.maple_event_helper.StarGestureService
import cn.maple.maple_event_helper.prefs
import cn.maple.maple_event_helper.solver.TapGate
import cn.maple.maple_event_helper.solver.TapGate.Target
import kotlin.math.*

/** Only the board is touchable. The window is removed from hit testing
 * between finger-up and the fresh frame used to dispatch a swipe. */
class BoardTap(
    private val ctx: Context,
    private val wm: WindowManager,
    private val params: WindowManager.LayoutParams,
    private val requestFrames: (Long) -> Unit,
    private val invalidate: () -> Unit
) {
    private val gate = TapGate()
    private var visible: Target? = null
    private var held: Target? = null
    private var sending: Target? = null
    private var awaiting: Target? = null
    private var deadline = 0L
    private var sx = 0f
    private var sy = 0f
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val layer = View(ctx).apply {
        visibility = View.GONE
        setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    held = visible
                    sx = e.rawX
                    sy = e.rawY
                }
                MotionEvent.ACTION_MOVE -> if (hypot(e.rawX-sx,e.rawY-sy)>slop) held=null
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> held=null
                MotionEvent.ACTION_UP -> {
                    val start = held
                    held = null
                    val target = visible
                    val now = SystemClock.elapsedRealtime()
                    if (target != null && start?.move === target.move && start.grid == target.grid &&
                        hypot(e.rawX-sx,e.rawY-sy)<=slop && e.eventTime-e.downTime<550 &&
                        gate.request(target,now)) {
                        hide()
                        requestFrames(now + TapGate.FRESH_FRAME_MS)
                        invalidate()
                    }
                }
            }
            true
        }
    }
    private val stale = Runnable {
        if (sending == null) {
            gate.cancel()
            hide()
            invalidate()
        }
    }

    fun attach() = wm.addView(layer,params)
    private fun hide() {
        visible=null
        held=null
        layer.visibility=View.GONE
    }
    fun reset() {
        gate.cancel()
        hide()
        sending=null
        awaiting=null
        layer.removeCallbacks(stale)
    }
    fun close() {
        reset()
        if (layer.isAttachedToWindow) wm.removeViewImmediate(layer)
    }
    val status: String? get() = when {
        sending != null -> "连线中"
        awaiting != null -> "确认中"
        gate.pending != null -> "核对中"
        visible != null -> "点棋盘连线"
        else -> null
    }

    fun refresh(target: Target?, confirmed: IntArray?) {
        val service = StarGestureService.active
        if (service == null || !ctx.prefs.getBoolean("tapMode",false)) {
            reset()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (sending != null) {
            if (now < deadline) return
            sending=null
            failure()
        }
        val last = awaiting
        if (last != null) {
            if (confirmed != null && last.move.cells.all { confirmed[it] == 0 }) {
                awaiting=null
            } else if (now >= deadline) {
                awaiting=null
                failure()
            } else return
        }
        if (target == null || now-target.timestamp !in 0L..450L) {
            hide()
            gate.cancel()
            return
        }
        layer.removeCallbacks(stale)
        layer.postDelayed(stale,750)
        if (gate.pending != null) {
            if (gate.consume(target,now)) {
                sending=target
                deadline=now+3200
                service.trace(target.grid,target.move,{
                    sending === target && ctx.prefs.getBoolean("tapMode",false)
                }) { success ->
                    if (sending === target) {
                        sending=null
                        if (success) {
                            awaiting=target
                            val released = SystemClock.elapsedRealtime()
                            deadline=released+1300
                            requestFrames(released)
                        } else failure()
                        invalidate()
                    }
                }
                return
            }
            if (gate.pending != null) return
        }
        val grid=target.grid
        if (visible?.grid != grid) {
            params.x=max(0,(grid.x-grid.dx*.46f).roundToInt())
            params.y=max(0,(grid.y-grid.dy*.46f).roundToInt())
            params.width=(grid.dx*12.92f).roundToInt()
            params.height=(grid.dy*9.92f).roundToInt()
            wm.updateViewLayout(layer,params)
        }
        visible=target
        layer.visibility=View.VISIBLE
    }

    private fun failure() {
        Toast.makeText(ctx,"未确认消除，请核对路线后再点一次",Toast.LENGTH_SHORT).show()
    }
}
