package nickrout.lenslauncher.ui

import android.animation.TimeAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Motion
import kotlin.math.abs

/** What a panel has to do for [HomePanels]. */
interface HomePanel {
    val view: View
    /** It starts to show: bring it up to date. */
    fun opening()
    /** It is fully open; [search] = ready to type. */
    fun opened(search: Boolean)
    /** It is off the screen. */
    fun closed()
}

/** How a panel leaves by itself. */
interface LeavePanel {
    /** An app covers it: gone at once. */
    fun now()
    /** Pulled down: it falls away from where it is. */
    fun down()
    /** Something home shows was changed in the panel: a favourite, a group, a limit. */
    fun changed() {}
}

/** A spring that takes over from the finger at the finger's own speed. Pure, so it is tested. */
class Spring(private val stiffness: Float = 420f, private val damping: Float = 37f) {
    var at = 0f
    var speed = 0f // per second
    var to = 0f

    /** Moves on by [seconds]; true once it rests at [to]. */
    fun step(seconds: Float): Boolean {
        var left = seconds.coerceIn(0f, 0.064f) // a long pause (a busy phone) must not fling it
        while (left > 0f) {
            val dt = minOf(left, 0.004f)
            speed += (-stiffness * (at - to) - damping * speed) * dt
            at += speed * dt
            left -= dt
        }
        if (abs(at - to) < 0.5f && abs(speed) < 30f) { at = to; speed = 0f; return true }
        return false
    }
}

/**
 * The app list (from the right) and the widgets (from the left), as part of home: they come out exactly as far as the
 * thumb pulls the line, can be pushed back halfway, and settle with a spring. Home steps back behind them.
 */
class HomePanels(private val home: AppCompatActivity, private val content: ViewGroup, private val behind: View) {

    enum class Side { APPS, WIDGETS }

    private val d = home.resources.displayMetrics.density
    private val themed: Context = ContextThemeWrapper(home, R.style.PanelTheme)
    private val sheets = arrayOfNulls<Sheet>(2)
    private var apps: AppListPanel? = null
    private var widgets: WidgetsPanel? = null
    private var side = Side.APPS
    private val spring = Spring()
    private var clock: TimeAnimator? = null
    private var showing = false
    private var whenOpen: (() -> Unit)? = null

    /** Anything of a panel on the screen, also halfway. */
    val isOpen get() = showing
    /** Told when home is covered and when it is free again (idle moments and suggestions wait). */
    var onChange: ((Boolean) -> Unit)? = null
    /** Told when a panel holds more than half of the screen, and when it no longer does: the bars' icons go with what is under them. */
    var onOver: ((Boolean) -> Unit)? = null
    var isOver = false
        private set
    /** Home has to catch up with something done in a panel. Coming back from one is no longer a return to home. */
    var onChanged: (() -> Unit)? = null

    private fun panel(s: Side): HomePanel = when (s) {
        Side.APPS -> apps ?: AppListPanel(home, themed, leave).also { apps = it }
        Side.WIDGETS -> widgets ?: WidgetsPanel(home, themed, leave).also { widgets = it }
    }

    private val leave = object : LeavePanel {
        override fun now() = closeNow()
        override fun changed() { onChanged?.invoke() }
        override fun down() {
            if (!showing) return
            stopClock()
            apps?.pause()
            val v = panel(side).view
            val from = v.translationY
            android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (Motion.reduced(home)) 1L else 220L
                interpolator = android.view.animation.AccelerateInterpolator(1.3f)
                addUpdateListener {
                    val p = it.animatedValue as Float
                    v.translationY = from + (v.height - from) * p
                    recede(1f - p)
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) = closeNow()
                })
                start()
            }
        }
    }

    private fun sheet(s: Side): Sheet = sheets[s.ordinal] ?: Sheet(home, s).also {
        val page = panel(s).view // it has the page colour, up to the edges of the screen
        it.addView(page, FrameLayout.LayoutParams(-1, -1))
        it.visibility = View.INVISIBLE // laid out and ready, so the first pull only has to move it
        content.addView(it, FrameLayout.LayoutParams(-1, -1))
        ViewCompat.setOnApplyWindowInsetsListener(it) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keys = insets.getInsets(WindowInsetsCompat.Type.ime())
            page.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keys.bottom))
            insets
        }
        ViewCompat.getRootWindowInsets(content)?.let { now -> ViewCompat.dispatchApplyWindowInsets(it, now) }
        sheets[s.ordinal] = it
    }

    /** While home sits quiet: make the app list now, so the first pull has it at once. */
    fun warmUp() { if (showing) return; sheet(Side.APPS); panel(Side.APPS).opening() }

    private fun width() = content.width.toFloat().coerceAtLeast(1f)

    /** The thumb has pulled [px] of the panel onto the screen. */
    fun drag(s: Side, px: Float) {
        begin(s)
        stopClock()
        place(px.coerceIn(0f, width()))
    }

    /** The thumb let go at [px], moving at [speed] pixels a second (positive = still pulling it out). */
    fun release(s: Side, px: Float, speed: Float) {
        if (!showing || s != side) return
        settle(opens(px / d, speed / d), speed)
    }

    fun open(s: Side, search: Boolean = false) {
        begin(s)
        settle(true, 0f, search)
    }

    fun close() { comingBack = false; if (showing) settle(false, 0f) }

    /** An app opens from the panel: gone at once, behind the app's own opening. */
    fun closeNow() {
        comingBack = false
        if (!showing) return
        stopClock()
        place(0f)
        end()
    }

    private fun begin(s: Side) {
        if (showing && s != side) closeNow()
        if (showing) return
        side = s
        showing = true
        spring.at = 0f; spring.speed = 0f
        val sheet = sheet(s)
        panel(s).opening()
        sheet.visibility = View.VISIBLE
        sheet.bringToFront()
        behind.setLayerType(View.LAYER_TYPE_HARDWARE, null) // home stands still behind it: drawn once, then only moved and dimmed
        place(0f)
        onChange?.invoke(true)
    }

    private fun place(px: Float) {
        spring.at = px
        val sheet = sheets[side.ordinal] ?: return
        val w = width()
        val was = sheet.translationX
        sheet.translationX = if (side == Side.APPS) w - px else px - w
        if ((was == 0f) != (sheet.translationX == 0f)) sheet.invalidate() // its edge line comes or goes
        recede((px / w).coerceIn(0f, 1f))
        over(showing && px > w / 2)
    }

    private fun over(yes: Boolean) { if (yes != isOver) { isOver = yes; onOver?.invoke(yes) } }

    private fun recede(p: Float) {
        behind.scaleX = 1f - 0.06f * p
        behind.scaleY = behind.scaleX
        behind.alpha = 1f - 0.6f * p
    }

    private fun settle(open: Boolean, speed: Float, search: Boolean = false) {
        if (!open) apps?.pause() // on its way out: a single match must not open any more
        spring.to = if (open) width() else 0f
        spring.speed = speed
        behind.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        behind.visibility = View.VISIBLE // it was hidden while fully covered, and it shows again from the first moment
        whenOpen = { panel(side).opened(search) }
        if (Motion.reduced(home) || android.provider.Settings.Global.getFloat(home.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) {
            place(spring.to)
            arrived()
            return
        }
        if (clock != null) return // already on its way: it turns round from where it is
        clock = TimeAnimator().apply {
            setTimeListener { _, _, delta ->
                val rests = spring.step(delta / 1000f)
                // it may lean a hair past fully open; there is nothing behind the edge to show
                place(spring.at.coerceIn(0f, width()))
                if (rests) { stopClock(); arrived() }
            }
            start()
        }
    }

    private fun arrived() {
        if (spring.to == 0f) end()
        else {
            behind.setLayerType(View.LAYER_TYPE_NONE, null)
            behind.visibility = View.INVISIBLE // covered: not drawn, no idle animations
            behind.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            whenOpen?.invoke()
        }
    }

    private fun end() {
        showing = false
        over(false)
        whenOpen = null
        sheets[side.ordinal]?.visibility = View.INVISIBLE
        behind.setLayerType(View.LAYER_TYPE_NONE, null)
        behind.visibility = View.VISIBLE
        behind.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        panel(side).closed()
        onChange?.invoke(false)
    }

    private fun stopClock() {
        clock?.let { clock = null; it.setTimeListener(null); it.cancel() }
        behind.visibility = View.VISIBLE
    }

    // ---- Back: the panel follows Android's own Back gesture, then closes

    fun backProgress(p: Float) { if (showing && clock == null) place(width() * (1f - 0.25f * p)); behind.visibility = View.VISIBLE }
    fun backCancelled() { if (showing) settle(true, 0f) }

    // ---- home's life

    fun started() { if (showing && side == Side.WIDGETS) widgets?.opening() }
    fun resumed() { if (showing) { panel(side).opening(); apps?.pause() } } // what was typed is still there: brought up to date, not acted on
    fun stopped() { widgets?.stop() }
    /** An app came, went or was hidden while the list is out. */
    fun appsChanged() { if (showing && side == Side.APPS) { apps?.opening(); apps?.pause() } }
    fun paused() { apps?.pause() }
    fun widgetsResult(request: Int, result: Int, data: android.content.Intent?) = (panel(Side.WIDGETS) as WidgetsPanel).onResult(request, result, data)
    fun permissionResult(request: Int) { widgets?.onPermission(request) }
    fun pendingWidget() = widgets?.pendingId ?: -1
    fun restorePendingWidget(id: Int) { if (id != -1) (panel(Side.WIDGETS) as WidgetsPanel).pendingId = id }

    /** Home is made again (turned, dark or light, another text size): the open panel and what was typed come back with it. */
    fun save(out: android.os.Bundle) {
        if (!showing || spring.to == 0f && clock != null || side == Side.APPS && apps?.leaving == true) return
        out.putInt(OPEN, side.ordinal)
        if (side == Side.APPS) out.putString(TYPED, apps?.typed)
    }

    private var comingBack = false // until home is drawn; the Home button says no to it

    fun restore(from: android.os.Bundle) {
        val s = Side.entries.getOrNull(from.getInt(OPEN, -1)) ?: return
        comingBack = true
        androidx.core.view.OneShotPreDrawListener.add(content) { // laid out, not drawn yet
            if (!comingBack || showing || home.isDestroyed) return@add
            comingBack = false
            begin(s)
            if (s == Side.APPS) from.getString(TYPED)?.let { apps?.typed = it }
            spring.to = width()
            place(spring.to)
            arrived()
        }
    }

    /** A panel's page: pushing it back the way it came closes it, following the finger. */
    @SuppressLint("ViewConstructor")
    private inner class Sheet(context: Context, private val s: Side) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop * 1.5f
        private var downX = 0f
        private var downY = 0f
        private var pushing = false
        private var notMine = false
        private var velocity: VelocityTracker? = null
        private val way = if (s == Side.APPS) 1f else -1f // towards the edge it came from
        private val cover = Runnable { if (showing && clock == null && spring.at >= this@HomePanels.width()) behind.visibility = View.INVISIBLE }

        // home shows again behind it as soon as the panel is touched: it may be pulled down or pushed aside
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { removeCallbacks(cover); behind.visibility = View.VISIBLE }
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) postDelayed(cover, 320)
            return super.dispatchTouchEvent(e)
        }

        init {
            isClickable = true // nothing falls through to home
            // the same full screen as home: with home hidden behind it, Android would otherwise move everything below the status bar
            @Suppress("DEPRECATION")
            systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }

        // a fine line along the edge that moves, so the panel reads as a sheet above home, also dark on dark
        private val edge = android.graphics.Paint().apply { color = (androidx.core.content.ContextCompat.getColor(themed, R.color.panelMute) and 0xFFFFFF) or 0x55000000 }
        override fun dispatchDraw(canvas: android.graphics.Canvas) {
            super.dispatchDraw(canvas)
            if (translationX == 0f) return
            val w = maxOf(1f, d)
            if (s == Side.APPS) canvas.drawRect(0f, 0f, w, height.toFloat(), edge) else canvas.drawRect(width - w, 0f, width.toFloat(), height.toFloat(), edge)
        }

        override fun requestDisallowInterceptTouchEvent(no: Boolean) {
            notMine = notMine || no // the letters on the right, a slider in a widget
            super.requestDisallowInterceptTouchEvent(no)
        }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; pushing = false; notMine = false; velocity?.recycle(); velocity = VelocityTracker.obtain(); track(e) }
                MotionEvent.ACTION_MOVE -> {
                    track(e)
                    val dx = (e.rawX - downX) * way
                    if (!notMine && dx > slop && dx > 2f * abs(e.rawY - downY)) {
                        pushing = true
                        downX = e.rawX // from here on, no jump
                        behind.visibility = View.VISIBLE
                        return true
                    }
                }
            }
            return false
        }

        // in screen coordinates: the sheet itself moves under the finger
        private fun track(e: MotionEvent) {
            val copy = MotionEvent.obtain(e)
            copy.offsetLocation(e.rawX - e.x, e.rawY - e.y)
            velocity?.addMovement(copy)
            copy.recycle()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!pushing) {
                if (e.actionMasked == MotionEvent.ACTION_MOVE) onInterceptTouchEvent(e)
                return true
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> { track(e); drag(s, width - ((e.rawX - downX) * way).coerceAtLeast(0f)) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    track(e)
                    velocity?.computeCurrentVelocity(1000)
                    val v = -(velocity?.xVelocity ?: 0f) * way
                    pushing = false
                    val pushed = (e.rawX - downX) * way
                    val shut = e.actionMasked == MotionEvent.ACTION_UP && closes(pushed / d, -v / d)
                    if (shut) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    settle(!shut, v)
                }
            }
            return true
        }
    }

    companion object {
        /**
         * Pulled [dp] out and let go at [speed] dp a second: does it open? A short quick pull does, as it always has; so
         * does a slow one past 36 dp. Moving back when you let go means you changed your mind.
         */
        private const val OPEN = "panel_open"
        private const val TYPED = "panel_typed"

        @JvmStatic
        fun opens(dp: Float, speed: Float): Boolean = when {
            speed < -90f -> false
            speed > 250f -> dp >= 20f
            else -> dp >= 36f
        }

        /** Pushed [dp] back towards its edge at [speed]: does it close? */
        @JvmStatic
        fun closes(dp: Float, speed: Float): Boolean = when {
            speed < -90f -> false
            speed > 350f -> dp >= 16f
            else -> dp >= 110f
        }
    }
}
