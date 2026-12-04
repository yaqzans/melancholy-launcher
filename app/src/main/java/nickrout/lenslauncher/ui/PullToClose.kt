package nickrout.lenslauncher.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import androidx.core.widget.NestedScrollView

/**
 * Pull down to close a panel, like any bottom sheet (Jakob's law, Fitts's law: no reaching for a top Back button).
 * Only when the list is already at its top and the finger moves clearly down. The panel follows the finger, with
 * resistance; past the threshold it closes, otherwise it springs back.
 */
object PullToClose {

    private const val THRESHOLD_DP = 120f
    private const val RESISTANCE = 0.55f

    private class Tracker(val target: View, val onClose: () -> Unit) {
        val slop = ViewConfiguration.get(target.context).scaledTouchSlop
        val threshold = THRESHOLD_DP * target.resources.displayMetrics.density
        var startY = 0f
        var pulling = false
        var armed = false
        var tracking = false // saw this gesture's first touch, so startY belongs to it

        fun down(y: Float) { startY = y; pulling = false; armed = false; tracking = true }

        // returns true once the gesture is a pull
        fun move(y: Float, atTop: Boolean): Boolean {
            if (!tracking) {
                // the panel only got this gesture part-way (a card or widget took the first touch, then the scroll took
                // over): start measuring here instead of from an old touch, which made a scroll up look like a long
                // pull down and closed the panel
                down(y)
                return false
            }
            val dy = y - startY
            if (!pulling && atTop && dy > slop) pulling = true
            if (pulling) {
                val offset = (dy * RESISTANCE).coerceAtLeast(0f)
                target.translationY = offset
                target.alpha = 1f - (offset / (threshold * 4)).coerceAtMost(0.4f)
                val nowArmed = offset > threshold
                if (nowArmed && !armed) target.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                armed = nowArmed
            }
            return pulling
        }

        fun up(): Boolean {
            tracking = false
            if (!pulling) return false
            pulling = false
            if (armed) onClose() else target.animate().translationY(0f).alpha(1f).setDuration(200).start()
            return true
        }
    }

    fun attach(list: RecyclerView, target: View, onClose: () -> Unit) {
        val t = Tracker(target, onClose)
        list.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> t.down(e.rawY)
                    MotionEvent.ACTION_MOVE -> return t.move(e.rawY, !rv.canScrollVertically(-1))
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                when (e.actionMasked) {
                    MotionEvent.ACTION_MOVE -> t.move(e.rawY, true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> t.up()
                }
            }
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attach(scroll: NestedScrollView, target: View, onClose: () -> Unit) {
        val t = Tracker(target, onClose)
        scroll.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { t.down(e.rawY); false }
                MotionEvent.ACTION_MOVE -> t.move(e.rawY, scroll.scrollY == 0)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> t.up()
                else -> false
            }
        }
    }
}
