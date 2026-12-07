package nickrout.lenslauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import nickrout.lenslauncher.util.FreeLayout
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The home grid, made big, for arranging free mode by hand. Hold an app or a group's name and drag:
 * - between apps: it moves there and the rest slide along (live);
 * - onto the middle of another app for a moment: they become a group (or it joins that app's group);
 * - into a box: it joins that group; out of a box: it leaves.
 * A group is dragged by its name. Tapping a group's name opens its name, colour and delete.
 */
@SuppressLint("ViewConstructor")
class ArrangeView(context: Context, private val ids: Array<String>, private val labels: Map<String, String>,
                  private val icons: Map<String, Bitmap>, private val ink: Int, homeGrid: IntArray?) : View(context) {

    interface Listener {
        fun onChanged(s: FreeLayout.State)
        fun onGroupTap(groupId: Int)
        fun newGroupName(s: FreeLayout.State): String
    }

    var listener: Listener? = null
    lateinit var state: FreeLayout.State
        private set

    // home's own grid (columns, rows, cells), so whatever is placed here lands in the same spot on home
    private val COLS = homeGrid?.get(0)?.takeIf { it > 0 } ?: 5
    private val homeRows = homeGrid?.get(1) ?: 0
    private val homeCount = homeGrid?.get(2) ?: 0
    private var scrollX = 0f
    private var downScrollX = 0f
    private var frozen: Map<Int, Int>? = null         // box shapes held still while dragging
    private val d = resources.displayMetrics.density
    private val padX = 10 * d
    private val padTop = 8 * d
    private var cw = 0f
    private var ch = 0f
    private var scroll = 0f
    private var shown: FreeLayout.State? = null      // what is drawn: the state, or a preview while dragging
    private var place: FreeLayout.Placement? = null
    private val now = HashMap<Int, FloatArray>()      // app index -> drawn centre (animated)
    private val boxNow = HashMap<Int, RectF>()        // group id -> drawn box (animated)

    // dragging
    private var downX = 0f
    private var downY = 0f
    private var downScroll = 0f
    private var scrolling = false
    private var dragKey: String? = null               // "a:id" or "g:id"
    private var fingerX = 0f
    private var fingerY = 0f
    private var preview: FreeLayout.State? = null
    private var previewTarget: String? = null
    private var hoverApp = -1
    private var hoverSince = 0L
    private var groupTarget = -1                      // app index to drop onto
    private var dragW = 1                             // the dragged box's shape, fixed for the whole drag
    private var dragH = 1
    private var pendingTarget: String? = null         // a target waits a moment before it moves things
    private var pendingSince = 0L
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPress = Runnable { startDrag() }

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * d; color = ink; textAlign = Paint.Align.CENTER }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boxLabel = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11.5f * d; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); letterSpacing = 0.06f
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * d; color = ink }
    private val tmp = RectF()

    fun setState(s: FreeLayout.State) {
        state = s
        shown = s
        relayout(snap = true)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cw = (w - 2 * padX) / min(COLS.toFloat(), 5.2f) // big icons; the grid can be wider than the screen
        ch = cw * 1.22f
        relayout(snap = true)
    }

    private fun relayout(snap: Boolean) {
        val s = shown ?: return
        if (cw <= 0f) return
        place = FreeLayout.place(s, ids, { n ->
            if (homeCount > 0 && n <= homeCount) intArrayOf(COLS, homeRows) else intArrayOf(COLS, ceil(n / COLS.toDouble()).toInt())
        }, true, frozen)
        if (snap) {
            now.clear(); boxNow.clear()
            place!!.cells.forEachIndexed { cell, app -> if (app >= 0) now[app] = centre(cell) }
            place!!.boxes.forEach { boxNow[it.group.id] = boxRect(it, RectF()) }
        }
        invalidate()
    }

    private fun centre(cell: Int): FloatArray {
        val c = cell % COLS
        val r = cell / COLS
        return floatArrayOf(padX + c * cw + cw / 2, padTop + r * ch + ch * 0.54f)
    }

    private fun boxRect(b: FreeLayout.Box, out: RectF): RectF {
        out.set(padX + b.col * cw + 3 * d, padTop + b.row * ch + 2 * d,
                padX + (b.col + b.w) * cw - 3 * d, padTop + (b.row + b.h) * ch - 2 * d)
        return out
    }

    private fun contentHeight(): Float {
        val p = place ?: return 0f
        val rows = (p.cells.indexOfLast { it >= 0 }.coerceAtLeast(0) / COLS) + 1
        val boxRows = p.boxes.maxOfOrNull { it.row + it.h } ?: 0
        return padTop + max(rows, boxRows) * ch + 120 * d
    }

    private fun maxScroll() = max(0f, contentHeight() - height)
    private fun maxScrollX() = max(0f, 2 * padX + COLS * cw - width)

    // ---- drawing

    override fun onDraw(canvas: Canvas) {
        val p = place ?: return
        var moving = false
        // ease everything toward where the layout says it is
        p.cells.forEachIndexed { cell, app ->
            if (app < 0) return@forEachIndexed
            val t = centre(cell)
            val c = now.getOrPut(app) { t.copyOf() }
            c[0] += (t[0] - c[0]) * 0.28f
            c[1] += (t[1] - c[1]) * 0.28f
            if (abs(t[0] - c[0]) > 0.5f || abs(t[1] - c[1]) > 0.5f) moving = true
        }
        canvas.save()
        canvas.translate(-scrollX, -scroll)
        for (b in p.boxes) {
            val t = boxRect(b, RectF())
            val r = boxNow.getOrPut(b.group.id) { RectF(t) }
            r.left += (t.left - r.left) * 0.28f; r.top += (t.top - r.top) * 0.28f
            r.right += (t.right - r.right) * 0.28f; r.bottom += (t.bottom - r.bottom) * 0.28f
            if (abs(t.left - r.left) + abs(t.top - r.top) + abs(t.right - r.right) + abs(t.bottom - r.bottom) > 1f) moving = true
            if (dragKey == FreeLayout.groupKey(b.group.id)) continue
            drawBox(canvas, b.group, r, lit = false)
        }
        val dragApp = dragKey?.takeIf { it.startsWith("a:") }?.substring(2)
        p.cells.forEachIndexed { _, app ->
            if (app < 0) return@forEachIndexed
            if (ids[app] == dragApp) return@forEachIndexed // drawn under the finger
            if (dragKey != null && dragKey!!.startsWith("g:") && shown?.groupOf(ids[app])?.id == dragKey!!.substring(2).toInt()) return@forEachIndexed
            val c = now[app] ?: return@forEachIndexed
            drawApp(canvas, app, c[0], c[1], 1f)
            if (app == groupTarget) canvas.drawCircle(c[0], c[1], cw * 0.4f, ring)
        }
        canvas.restore()
        // the thing being dragged, under the finger, a little bigger
        val key = dragKey
        if (key != null) {
            if (key.startsWith("a:")) {
                val i = ids.indexOf(key.substring(2))
                if (i >= 0) drawApp(canvas, i, fingerX, fingerY - cw * 0.35f, 1.15f)
            } else {
                val g = state.group(key.substring(2).toInt())
                if (g != null) {
                    val w = dragW * cw - 6 * d
                    val h = dragH * ch - 4 * d
                    val box = RectF(fingerX - w / 2, fingerY - 14 * d, fingerX + w / 2, fingerY - 14 * d + h)
                    drawBox(canvas, g, box, lit = true)
                    g.apps.filter { it in labels }.forEachIndexed { k, id ->
                        val i = ids.indexOf(id)
                        if (i >= 0) drawApp(canvas, i, box.left + (k % dragW) * cw + cw / 2 - 3 * d, box.top + (k / dragW) * ch + ch * 0.54f, 1f)
                    }
                }
            }
            autoScroll()
            checkHover()
            if (pendingTarget != null) retarget()
            moving = true
        }
        if (moving) postInvalidateOnAnimation()
    }

    private fun drawBox(canvas: Canvas, g: FreeLayout.Group, r: RectF, lit: Boolean) {
        val radius = 18 * d
        boxPaint.style = Paint.Style.FILL
        boxPaint.color = (g.colour and 0x00FFFFFF) or (if (lit) 0x4D000000 else 0x29000000)
        canvas.drawRoundRect(r, radius, radius, boxPaint)
        boxPaint.style = Paint.Style.STROKE
        boxPaint.strokeWidth = (if (lit) 2.5f else 1.3f) * d
        boxPaint.color = (g.colour and 0x00FFFFFF) or 0xC8000000.toInt()
        canvas.drawRoundRect(r, radius, radius, boxPaint)
        boxLabel.color = g.colour
        val name = TextUtils.ellipsize(g.name.uppercase(), boxLabel, r.width() - 24 * d, TextUtils.TruncateAt.END).toString()
        canvas.drawText(name, r.left + 12 * d, r.top + 15 * d, boxLabel)
    }

    private fun drawApp(canvas: Canvas, app: Int, x: Float, y: Float, scale: Float) {
        val id = ids[app]
        val s = cw * 0.56f * scale
        icons[id]?.let { tmp.set(x - s / 2, y - s / 2 - 4 * d, x + s / 2, y + s / 2 - 4 * d); canvas.drawBitmap(it, null, tmp, iconPaint) }
        val label = TextUtils.ellipsize(labels[id] ?: "", text, cw - 6 * d, TextUtils.TruncateAt.END).toString()
        canvas.drawText(label, x, y + s / 2 + 12 * d, text)
    }

    // ---- touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; downScroll = scroll; downScrollX = scrollX; scrolling = false
                fingerX = e.x; fingerY = e.y
                postDelayed(longPress, 260)
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                fingerX = e.x; fingerY = e.y
                if (dragKey != null) {
                    retarget()
                    invalidate()
                } else if (scrolling || hypot(e.x - downX, e.y - downY) > slop) {
                    removeCallbacks(longPress)
                    scrolling = true
                    scroll = (downScroll - (e.y - downY)).coerceIn(0f, maxScroll())
                    scrollX = (downScrollX - (e.x - downX)).coerceIn(0f, maxScrollX())
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (dragKey != null) drop()
                else if (!scrolling) tap(e.x, e.y)
                scrolling = false
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                cancelDrag()
            }
        }
        return true
    }

    private fun tap(x: Float, y: Float) {
        labelAt(x + scrollX, y + scroll)?.let { listener?.onGroupTap(it) }
    }

    // the name strip at the top of a box
    private fun labelAt(x: Float, y: Float): Int? {
        val p = place ?: return null
        for (b in p.boxes) {
            val r = boxRect(b, RectF())
            if (x >= r.left && x <= r.right && y >= r.top && y <= r.top + 22 * d) return b.group.id
        }
        return null
    }

    private fun appAt(x: Float, y: Float): Int {
        val p = place ?: return -1
        if (x < padX || y < padTop) return -1
        val c = ((x - padX) / cw).toInt()
        val r = ((y - padTop) / ch).toInt()
        if (c >= COLS) return -1
        val cell = r * COLS + c
        return if (cell < p.cells.size) p.cells[cell] else -1
    }

    private fun startDrag() {
        val y = downY + scroll
        val downCX = downX + scrollX
        val group = labelAt(downCX, y)
        dragKey = when {
            group != null -> FreeLayout.groupKey(group)
            else -> appAt(downCX, y).takeIf { it >= 0 }?.let { FreeLayout.appKey(ids[it]) }
        }
        if (dragKey == null) return
        if (group != null) {
            val b = place?.boxes?.firstOrNull { it.group.id == group }
            dragW = b?.w ?: 1; dragH = b?.h ?: 1
        }
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        frozen = place?.boxes?.associate { it.group.id to it.w } // shapes hold still until you let go
        preview = FreeLayout.copy(state)
        previewTarget = null
        invalidate()
    }

    // where would it go if let go now? Between apps: move there (live). On the middle of an app: wait to group.
    private fun retarget() {
        val key = dragKey ?: return
        val p = place ?: return
        val x = fingerX + scrollX
        // an app being dragged is drawn above the finger (so the finger does not hide it): aim with the icon, not the finger
        val y = fingerY + scroll - if (key.startsWith("a:")) cw * 0.35f else 0f
        if (x < padX || x > padX + COLS * cw) return
        val c = ((x - padX) / cw).toInt().coerceIn(0, COLS - 1)
        val r = ((y - padTop) / ch).toInt().coerceAtLeast(0)
        val cell = r * COLS + c
        val app = if (cell < p.cells.size) p.cells[cell] else -1
        val centre = if (cell < p.cells.size) centre(cell) else null
        val nearMiddle = centre != null && hypot(x - centre[0], y - centre[1]) < cw * 0.36f
        val dragged = if (key.startsWith("a:")) key.substring(2) else null
        // over the thing being dragged (it has already moved under the finger): keep the current preview
        if (app >= 0 && ids[app] == dragged) return
        if (dragged == null && app >= 0 && (shown ?: state).groupOf(ids[app])?.id == key.substring(2).toInt()) return
        if (dragged == null && app < 0 && cell < p.cells.size && boxAt(cell)?.group?.id == key.substring(2).toInt()) return
        if (dragged != null && app >= 0 && ids[app] != dragged && nearMiddle) {
            if (hoverApp != app) { hoverApp = app; hoverSince = SystemClock.uptimeMillis(); groupTarget = -1 }
            return // hold still over an app to group; checked every frame
        }
        hoverApp = -1
        if (groupTarget >= 0) { groupTarget = -1 }
        val after = centre != null && x > centre[0]
        val s0 = shown ?: state
        val target: String = when {
            app < 0 && cell >= p.cells.size -> "end"
            app < 0 -> boxAt(cell)?.let { "box:${it.group.id}:end" } ?: "end"
            else -> {
                val id = ids[app]
                val g = s0.groupOf(id)
                if (dragged != null && g != null) {
                    // inside a box: join it, before or after this app
                    val i = g.apps.indexOf(id) + if (after) 1 else 0
                    "box:${g.id}:${g.apps.getOrNull(i) ?: "end"}"
                } else {
                    val k = if (g != null) FreeLayout.groupKey(g.id) else FreeLayout.appKey(id)
                    val i = s0.order.indexOf(k) + if (after) 1 else 0
                    "before:${s0.order.getOrNull(i) ?: "end"}"
                }
            }
        }
        if (target == previewTarget) { pendingTarget = null; return }
        val t = SystemClock.uptimeMillis()
        if (target != pendingTarget) { pendingTarget = target; pendingSince = t; return }
        if (t - pendingSince < 140) return // settle first, so passing over things never shuffles them
        pendingTarget = null
        previewTarget = target
        val pv = FreeLayout.copy(state)
        applyTarget(pv, key, target)
        preview = pv
        shown = pv
        relayout(snap = false)
    }

    private fun boxAt(cell: Int): FreeLayout.Box? {
        val p = place ?: return null
        val c = cell % COLS
        val r = cell / COLS
        return p.boxes.firstOrNull { c >= it.col && c < it.col + it.w && r >= it.row && r < it.row + it.h }
    }

    private fun applyTarget(s: FreeLayout.State, key: String, target: String) {
        when {
            target == "end" -> FreeLayout.moveBefore(s, key, null)
            target.startsWith("before:") -> target.removePrefix("before:").let { b ->
                FreeLayout.moveBefore(s, key, if (b == "end") null else b)
            }
            target.startsWith("box:") && key.startsWith("a:") -> {
                val parts = target.split(":", limit = 3)
                FreeLayout.joinBefore(s, key.substring(2), parts[1].toInt(), parts[2].takeIf { it != "end" })
            }
        }
    }

    private fun checkHover() {
        if (hoverApp >= 0 && groupTarget != hoverApp && SystemClock.uptimeMillis() - hoverSince > 300) {
            groupTarget = hoverApp
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    private fun autoScroll() {
        val edge = 60 * d
        val step = when {
            fingerY < edge -> -(edge - fingerY) * 0.25f
            fingerY > height - edge -> (fingerY - (height - edge)) * 0.25f
            else -> 0f
        }
        val stepX = when {
            fingerX < edge -> -(edge - fingerX) * 0.25f
            fingerX > width - edge -> (fingerX - (width - edge)) * 0.25f
            else -> 0f
        }
        if (step != 0f || stepX != 0f) {
            scroll = (scroll + step).coerceIn(0f, maxScroll())
            scrollX = (scrollX + stepX).coerceIn(0f, maxScrollX())
            retarget()
        }
    }

    private fun drop() {
        val key = dragKey
        if (key != null) {
            if (groupTarget >= 0 && key.startsWith("a:")) {
                FreeLayout.dropOnto(state, key.substring(2), ids[groupTarget], listener?.newGroupName(state) ?: "Group")
            } else {
                preview?.let { state.order.clear(); state.order.addAll(it.order); state.groups.clear(); state.groups.addAll(it.groups) }
            }
            listener?.onChanged(state)
        }
        dragKey = null; preview = null; previewTarget = null; hoverApp = -1; groupTarget = -1
        frozen = null
        shown = state
        relayout(snap = false)
    }

    private fun cancelDrag() {
        frozen = null
        dragKey = null; preview = null; previewTarget = null; hoverApp = -1; groupTarget = -1
        shown = state
        relayout(snap = false)
    }

    /** After a change from outside (rename, delete). */
    fun refresh() {
        shown = state
        relayout(snap = false)
    }
}
