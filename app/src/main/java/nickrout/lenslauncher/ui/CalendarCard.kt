package nickrout.lenslauncher.ui

import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.NextEvent
import nickrout.lenslauncher.util.Settings
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * The calendar card in the widgets panel (docs/mockups/calendar-card.png): a month in Pollex colours with a dot under
 * days that have events, and the chosen day's events below. Reads the phone's calendars (Google Calendar syncs into
 * them), so it needs calendar access; without it the card offers to ask.
 */
object CalendarCard {

    const val REQUEST_CALENDAR = 42
    private val io = Executors.newSingleThreadExecutor()

    class Event(val id: Long, val title: String, val begin: Long, val allDay: Boolean, val color: Int, val startDay: Int, val endDay: Int)

    /** Local Julian day number, the same count CalendarContract uses for START_DAY / END_DAY. */
    @JvmStatic
    fun julian(millis: Long): Int {
        val local = millis + TimeZone.getDefault().getOffset(millis)
        return (Math.floorDiv(local, 86_400_000L) + 2_440_588L).toInt()
    }

    private fun julian(c: Calendar): Int = julian(c.timeInMillis)

    @JvmStatic
    fun load(activity: Activity, card: LinearLayout) {
        if (!Settings(activity).getBoolean(Settings.KEY_CALENDAR_CARD)) {
            card.visibility = View.GONE
            return
        }
        if (!NextEvent.hasAccess(activity)) {
            askForAccess(activity, card)
            return
        }
        State(activity, card).show()
    }

    private fun askForAccess(activity: Activity, card: LinearLayout) {
        val d = activity.resources.displayMetrics.density
        card.removeAllViews()
        card.addView(label(activity, activity.getString(R.string.calendar_label)))
        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.calendar_needs_access)
            setTextColor(ContextCompat.getColor(activity, R.color.panelInk))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, (8 * d).toInt(), 0, (4 * d).toInt())
        })
        card.setOnClickListener {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                activity.requestPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR), REQUEST_CALENDAR)
            }
        }
        card.visibility = View.VISIBLE
    }

    private fun label(activity: Activity, s: String) = TextView(activity).apply {
        text = s.uppercase()
        setTextColor(ContextCompat.getColor(activity, R.color.panelMute))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        letterSpacing = 0.08f
    }

    /** One card on screen: the month shown, the chosen day, and the events read for that month. */
    private class State(val activity: Activity, val card: LinearLayout) {
        val d = activity.resources.displayMetrics.density
        val ink = ContextCompat.getColor(activity, R.color.panelInk)
        val mute = ContextCompat.getColor(activity, R.color.panelMute)
        val accent = try {
            android.graphics.Color.parseColor(Settings(activity).getString(Settings.KEY_HIGHLIGHT_COLOR))
        } catch (e: Exception) { 0xFFE0643A.toInt() }
        val today: Int get() = julian(System.currentTimeMillis()) // live, so a panel left open past midnight follows
        val month: Calendar = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); clearTime(this) }
        var selected = today
        var events: List<Event> = emptyList()
        val title = label(activity, "")
        val grid = MonthGrid(activity)
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        fun show() {
            card.removeAllViews()
            card.setOnClickListener(null)
            card.isClickable = false
            card.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(title, LinearLayout.LayoutParams(0, -2, 1f))
                addView(arrow("‹") { moveMonth(-1) })
                addView(arrow("›") { moveMonth(1) })
            })
            card.addView(grid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * d).toInt() })
            card.addView(View(activity).apply { setBackgroundColor((ink and 0x00FFFFFF) or 0x1A000000) },
                LinearLayout.LayoutParams(-1, (1 * d).toInt().coerceAtLeast(1)).apply {
                    topMargin = (8 * d).toInt(); bottomMargin = (6 * d).toInt()
                })
            card.addView(list)
            card.visibility = View.VISIBLE
            reload()
        }

        fun arrow(s: String, onTap: () -> Unit) = TextView(activity).apply {
            text = s
            setTextColor(mute)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            minWidth = (40 * d).toInt()
            minHeight = (36 * d).toInt()
            background = ContextCompat.getDrawable(activity, R.drawable.app_row_bg)
            contentDescription = if (s == "‹") "Previous month" else "Next month"
            setOnClickListener { onTap() }
        }

        fun moveMonth(by: Int) {
            month.add(Calendar.MONTH, by)
            val inMonth = Calendar.getInstance().apply { timeInMillis = month.timeInMillis }
            // keep today chosen in its own month, else the first of the month
            selected = if (julian(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); clearTime(this) }) == julian(inMonth)) today
            else julian(inMonth)
            reload()
        }

        fun firstCell(): Calendar = Calendar.getInstance().apply {
            timeInMillis = month.timeInMillis
            add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))
        }

        fun reload() {
            title.text = DateFormat.format("MMMM yyyy", month).toString().uppercase()
            val from = firstCell().timeInMillis
            val to = from + 56L * 86_400_000L // six weeks shown plus room for "next day with events"
            grid.invalidate()
            val app = activity.applicationContext
            io.execute {
                val read = try { query(app, from, to) } catch (e: Exception) { emptyList() }
                card.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    events = read
                    grid.requestLayout()
                    grid.invalidate()
                    fillList()
                }
            }
        }

        fun onDay(day: Int) = events.filter { day in it.startDay..it.endDay }.sortedWith(compareBy({ !it.allDay }, { it.begin }))

        fun fillList() {
            list.removeAllViews()
            val chosen = onDay(selected)
            list.addView(label(activity, dayName(selected)))
            if (chosen.isEmpty()) {
                list.addView(TextView(activity).apply {
                    text = activity.getString(R.string.calendar_nothing)
                    setTextColor(mute)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
                })
            } else {
                chosen.take(4).forEach { list.addView(row(it)) }
            }
            if (selected == today) {
                // and the next day that has something, so the card always looks a little ahead
                val next = (today + 1..today + 14).firstOrNull { onDay(it).isNotEmpty() }
                if (next != null) {
                    list.addView(label(activity, dayName(next)), LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * d).toInt() })
                    onDay(next).take(2).forEach { list.addView(row(it)) }
                }
            }
        }

        fun dayName(day: Int): String {
            if (day == today) return activity.getString(R.string.calendar_today)
            if (day == today + 1) return activity.getString(R.string.clock_event_tomorrow)
            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, day - today) }
            return DateFormat.format("EEEE d", c).toString()
        }

        fun row(e: Event) = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (7 * d).toInt(), 0, (7 * d).toInt())
            background = ContextCompat.getDrawable(activity, R.drawable.app_row_bg)
            addView(View(activity).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (e.color != 0) e.color or 0xFF000000.toInt() else accent); cornerRadius = 2 * d
                }
            }, LinearLayout.LayoutParams((3 * d).toInt(), (22 * d).toInt()).apply { marginEnd = (12 * d).toInt() })
            addView(TextView(activity).apply {
                text = if (e.allDay) activity.getString(R.string.calendar_all_day) else
                    DateFormat.format(if (DateFormat.is24HourFormat(activity)) "H:mm" else "h:mm a", e.begin).toString()
                        .replace("AM", "am").replace("PM", "pm")
                setTextColor(mute)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            }, LinearLayout.LayoutParams((74 * d).toInt(), -2))
            addView(TextView(activity).apply {
                text = e.title
                setTextColor(ink)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
            contentDescription = e.title
            setOnClickListener {
                // open the event in the calendar app
                val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id)
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
                    })
                } catch (ex: Exception) { }
            }
        }

        /** Six weeks of days, today filled in the accent, the chosen day ringed, a dot under days with events. */
        inner class MonthGrid(ctx: android.content.Context) : View(ctx) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
            private val rowH = 38f * d
            private val headH = 22f * d
            private val letters: List<String> = (0 until 7).map { i ->
                val c = Calendar.getInstance()
                c.set(Calendar.DAY_OF_WEEK, (c.firstDayOfWeek - 1 + i) % 7 + 1)
                DateFormat.format("EEEEE", c).toString()
            }

            private var held = false

            init {
                contentDescription = "Month"
                // holding the month holds the whole card (its menu: remove)
                setOnLongClickListener { held = true; card.performLongClick() }
            }

            fun rows(): Int {
                val first = julian(firstCell())
                val last = julian(Calendar.getInstance().apply {
                    timeInMillis = month.timeInMillis; set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                })
                return (last - first) / 7 + 1
            }

            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (headH + rows() * rowH).toInt())
            }

            override fun onDraw(canvas: Canvas) {
                val cw = width / 7f
                p.typeface = Typeface.DEFAULT
                p.textSize = 11f * d
                p.color = mute
                for (i in 0 until 7) canvas.drawText(letters[i], cw * i + cw / 2f, 14f * d, p)
                val first = julian(firstCell())
                val monthIndex = month.get(Calendar.MONTH)
                val withEvents = HashSet<Int>()
                for (e in events) for (day in e.startDay..e.endDay) withEvents.add(day)
                val c = firstCell()
                p.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                for (r in 0 until rows()) for (col in 0 until 7) {
                    val day = first + r * 7 + col
                    val cx = cw * col + cw / 2f
                    val cy = headH + r * rowH + rowH / 2f - 2f * d
                    val inMonth = c.get(Calendar.MONTH) == monthIndex
                    if (day == today) {
                        p.style = Paint.Style.FILL; p.color = accent
                        canvas.drawCircle(cx, cy, 15f * d, p)
                    } else if (day == selected) {
                        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = mute
                        canvas.drawCircle(cx, cy, 15f * d, p)
                    }
                    p.style = Paint.Style.FILL
                    p.textSize = 15f * d
                    p.color = when {
                        day == today -> 0xFFFFFFFF.toInt()
                        inMonth -> ink
                        else -> (mute and 0x00FFFFFF) or 0x73000000
                    }
                    canvas.drawText(c.get(Calendar.DAY_OF_MONTH).toString(), cx, cy + 5f * d, p)
                    if (day in withEvents && inMonth) {
                        p.color = if (day == today) accent else mute
                        canvas.drawCircle(cx, cy + 19f * d, 2f * d, p)
                    }
                    c.add(Calendar.DAY_OF_MONTH, 1)
                }
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) held = false
                super.onTouchEvent(event) // long-press timing
                if (event.actionMasked == MotionEvent.ACTION_DOWN) return true
                if (event.actionMasked == MotionEvent.ACTION_UP && event.y > headH && !held) {
                    val col = (event.x / (width / 7f)).toInt().coerceIn(0, 6)
                    val r = ((event.y - headH) / rowH).toInt().coerceIn(0, rows() - 1)
                    selected = julian(firstCell()) + r * 7 + col
                    invalidate()
                    fillList()
                    performClick()
                    return true
                }
                return super.onTouchEvent(event)
            }

            override fun performClick(): Boolean = super.performClick()
        }
    }

    private fun clearTime(c: Calendar) {
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    }

    private fun query(context: android.content.Context, from: Long, to: Long): List<Event> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from); ContentUris.appendId(it, to)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.START_DAY, CalendarContract.Instances.END_DAY, CalendarContract.Instances.END,
        )
        val out = ArrayList<Event>()
        context.contentResolver.query(uri, cols, "${CalendarContract.Instances.VISIBLE} = 1", null,
            "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                val allDay = c.getInt(3) == 1
                val begin = c.getLong(2)
                var startDay = c.getInt(5)
                var endDay = maxOf(startDay, julian(c.getLong(7) - 1)) // ends at midnight: not on the next day
                if (allDay) {
                    // all-day events run from UTC midnight to the next UTC midnight: count their days in UTC, and the
                    // end is exclusive, so a one-day event covers one day
                    val end = c.getLong(7)
                    startDay = (Math.floorDiv(begin, 86_400_000L) + 2_440_588L).toInt()
                    endDay = maxOf(startDay, (Math.floorDiv(end - 1, 86_400_000L) + 2_440_588L).toInt())
                }
                out.add(Event(c.getLong(0), c.getString(1)?.trim().orEmpty().ifEmpty {
                    context.getString(R.string.clock_event_untitled) }, begin, allDay, c.getInt(4), startDay, endDay))
            }
        }
        // two calendars often hold the same event (two holiday calendars, a shared invite): show it once
        return out.distinctBy { listOf(it.title.lowercase(), it.allDay, if (it.allDay) it.startDay.toLong() else it.begin) }
    }
}
