package nickrout.lenslauncher.ui

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * An app widget that can be held: after a long press anywhere on it (even on its buttons) [onHold] runs and the touch
 * goes no further, so a widget can be resized, moved or removed the way people expect from any home screen.
 */
class HoldableWidgetHostView(context: Context) : AppWidgetHostView(context) {

    var onHold: (() -> Unit)? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var held = false
    private val hold = Runnable {
        held = true
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        onHold?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = false
                downX = ev.x
                downY = ev.y
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) removeCallbacks(hold)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(hold)
        }
        return held // once held, the widget's own buttons never see the rest of this touch
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) removeCallbacks(hold)
        return held || super.onTouchEvent(ev)
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        removeCallbacks(hold)
    }
}
