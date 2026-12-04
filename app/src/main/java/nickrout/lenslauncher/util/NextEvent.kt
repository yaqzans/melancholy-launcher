package nickrout.lenslauncher.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.R

/**
 * "Under the date" = Next event: the next calendar event in the coming week that has not ended yet, as one short line
 * ("Lab meeting · 3:00 pm", "Lab meeting · Tomorrow 9:00 am"). Needs calendar access. Call [line] off the main thread.
 */
object NextEvent {

    // the event the line shows, so tapping the line opens that event (0 = none)
    @JvmStatic var shownId: Long = 0L
    @JvmStatic var shownBegin: Long = 0L
    @JvmStatic var shownEnd: Long = 0L

    @JvmStatic
    fun hasAccess(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    @JvmStatic
    fun line(context: Context): String {
        shownId = 0L
        if (!hasAccess(context)) return context.getString(R.string.clock_event_no_access)
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, now - DateUtils.DAY_IN_MILLIS)
            android.content.ContentUris.appendId(it, now + 7 * DateUtils.DAY_IN_MILLIS)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_ID,
        )
        // a day back, because all-day events end at UTC midnight, which is not the end of the local day
        val sel = "${CalendarContract.Instances.END} > ? AND ${CalendarContract.Instances.VISIBLE} = 1"
        val today = nickrout.lenslauncher.ui.CalendarCard.julian(now)
        try {
            context.contentResolver.query(uri, cols, sel, arrayOf((now - DateUtils.DAY_IN_MILLIS).toString()),
                "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(0)?.trim().orEmpty().ifEmpty { context.getString(R.string.clock_event_untitled) }
                    val begin = c.getLong(1)
                    val end = c.getLong(2)
                    val allDay = c.getInt(3) == 1
                    val over = if (allDay) utcDay(end - 1) < today else end <= now
                    if (over) continue
                    shownId = c.getLong(4); shownBegin = begin; shownEnd = end
                    return "$title  ·  ${whenText(context, begin, allDay, now)}"
                }
            }
        } catch (e: Exception) {
            return context.getString(R.string.clock_event_none)
        }
        return context.getString(R.string.clock_event_none)
    }

    private fun whenText(context: Context, begin: Long, allDay: Boolean, now: Long): String {
        // all-day events are stored at UTC midnight: read their day in UTC, not in the phone's zone
        val day = java.util.Calendar.getInstance(if (allDay) java.util.TimeZone.getTimeZone("UTC") else java.util.TimeZone.getDefault())
            .apply { timeInMillis = begin }
        val days = (if (allDay) utcDay(begin) else nickrout.lenslauncher.ui.CalendarCard.julian(begin)) -
            nickrout.lenslauncher.ui.CalendarCard.julian(now)
        val dayWord = when {
            days <= 0 -> if (allDay) context.getString(R.string.clock_event_today) else ""
            days == 1 -> context.getString(R.string.clock_event_tomorrow)
            else -> DateFormat.format("EEE", day).toString()
        }
        if (allDay) return dayWord
        if (begin <= now) return context.getString(R.string.clock_event_now)
        val time = DateFormat.format(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a", begin).toString()
            .replace("AM", "am").replace("PM", "pm")
        return if (dayWord.isEmpty()) time else "$dayWord $time"
    }

    private fun utcDay(millis: Long): Int = (Math.floorDiv(millis, 86_400_000L) + 2_440_588L).toInt()
}
