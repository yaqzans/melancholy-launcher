package nickrout.lenslauncher.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SystemUsage
import java.util.concurrent.Executors

/**
 * The "Today" card at the top of the widgets panel: today's screen time and the three apps that used most of it
 * (docs/mockups/today-card.png). Read in the background; the card appears only when there is something to show.
 */
object TodayCard {

    private val io = Executors.newSingleThreadExecutor()

    @JvmStatic
    fun load(activity: Activity, card: LinearLayout) {
        if (!Settings(activity).getBoolean(Settings.KEY_TODAY_CARD)) {
            card.visibility = View.GONE
            return
        }
        if (!SystemUsage.hasAccess(activity)) {
            // on by default, so say what it needs instead of staying invisible
            askForAccess(activity, card)
            return
        }
        card.setOnClickListener(null)
        card.isClickable = false
        val app = activity.applicationContext
        io.execute {
            val times = try { SystemUsage.today(app) } catch (e: Exception) { emptyMap() }
            val total = times.values.sum()
            if (total < 60_000L) return@execute // under a minute, or no Usage access: no card
            val top = times.entries.sortedByDescending { it.value }.take(3)
            val week = try { SystemUsage.week(app) } catch (e: Exception) { LongArray(7) }
            week[6] = total // the same number as the big one, even if a few seconds passed
            card.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                fill(activity, card, total, top.map { it.key to it.value }, week)
            }
        }
    }

    private fun askForAccess(activity: Activity, card: LinearLayout) {
        val d = activity.resources.displayMetrics.density
        card.removeAllViews()
        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.today_label).uppercase()
            setTextColor(ContextCompat.getColor(activity, R.color.panelMute))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            letterSpacing = 0.08f
        })
        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.today_needs_access)
            setTextColor(ContextCompat.getColor(activity, R.color.panelInk))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, (8 * d).toInt(), 0, (4 * d).toInt())
        })
        card.setOnClickListener {
            try {
                activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (e: Exception) { }
        }
        card.visibility = View.VISIBLE
    }

    private fun fill(activity: Activity, card: LinearLayout, total: Long, top: List<Pair<String, Long>>, week: LongArray) {
        val d = activity.resources.displayMetrics.density
        val ink = ContextCompat.getColor(activity, R.color.panelInk)
        val mute = ContextCompat.getColor(activity, R.color.panelMute)
        val accent = try {
            android.graphics.Color.parseColor(Settings(activity).getString(Settings.KEY_HIGHLIGHT_COLOR))
        } catch (e: Exception) { 0xFFE0643A.toInt() }
        card.removeAllViews()

        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.today_label).uppercase()
            setTextColor(mute)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            letterSpacing = 0.08f
        })
        card.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            addView(TextView(activity).apply {
                text = duration(total)
                setTextColor(ink)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
                typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
                letterSpacing = -0.02f
            })
            addView(TextView(activity).apply {
                text = activity.getString(R.string.today_on_screen)
                setTextColor(mute)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding((8 * d).toInt(), 0, 0, (8 * d).toInt())
            })
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (6 * d).toInt() })

        // the last 7 days, today in the accent: is today a normal day?
        val past = week.take(6).filter { it >= 60_000L }
        if (past.isNotEmpty()) {
            val usual = past.sum() / past.size
            card.addView(Week(activity, week, usual, accent, (ink and 0x00FFFFFF) or 0x24000000,
                (ink and 0x00FFFFFF) or 0x59000000, mute), LinearLayout.LayoutParams(-1, (64 * d).toInt()))
            card.addView(TextView(activity).apply {
                text = activity.getString(R.string.today_usual, duration(usual))
                setTextColor(mute)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (4 * d).toInt(); bottomMargin = (4 * d).toInt() })
        }

        val apps = AppsSingleton.getInstance().apps
        val icons = AppsSingleton.getInstance().appIcons
        val max = top.firstOrNull()?.second ?: 1L
        for ((pkg, ms) in top) {
            val i = apps.indexOfFirst { it.packageName.toString() == pkg }
            val label = if (i >= 0) apps[i].label.toString() else try {
                activity.packageManager.getApplicationLabel(activity.packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) { pkg }
            val icon: Bitmap? = if (i >= 0 && i < icons.size) icons[i] else null
            card.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(ImageView(activity).apply { setImageBitmap(icon) },
                    LinearLayout.LayoutParams((26 * d).toInt(), (26 * d).toInt()))
                addView(TextView(activity).apply {
                    text = label
                    setTextColor(ink)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams((96 * d).toInt(), -2).apply { marginStart = (12 * d).toInt() })
                addView(Bar(activity, ms.toFloat() / max, accent, (ink and 0x00FFFFFF) or 0x1F000000),
                    LinearLayout.LayoutParams(0, (12 * d).toInt(), 1f))
                addView(TextView(activity).apply {
                    text = duration(ms)
                    setTextColor(mute)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    gravity = Gravity.END
                }, LinearLayout.LayoutParams((64 * d).toInt(), -2))
                contentDescription = "$label, ${duration(ms)}"
                // a tap opens the app: the card is a shortcut to what you actually use today, not just a report
                if (i >= 0) {
                    val app = apps[i]
                    background = androidx.core.content.ContextCompat.getDrawable(activity, R.drawable.app_row_bg)
                    setOnClickListener { v ->
                        val r = android.graphics.Rect()
                        v.getGlobalVisibleRect(r)
                        nickrout.lenslauncher.util.AppUtil.launchComponent(activity, app.packageName.toString(),
                            app.name.toString(), v, r)
                    }
                }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * d).toInt() })
        }
        card.alpha = 0f
        card.visibility = View.VISIBLE
        card.animate().alpha(1f).setDuration(220).start()
    }

    private fun duration(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60} h ${m % 60} m" else "$m m"
    }

    /** Seven day bars, oldest left, today (last) in the accent, a dashed line at the usual day, day letters below. */
    private class Week(ctx: android.content.Context, val days: LongArray, val usual: Long, val today: Int,
                       val bar: Int, val line: Int, val label: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val d = resources.displayMetrics.density
        private val letters: List<String> = (0 until 7).map { i ->
            val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, i - 6) }
            android.text.format.DateFormat.format("EEEEE", c).toString()
        }

        override fun onDraw(canvas: Canvas) {
            val textH = 14f * d
            val top = 6f * d
            val bottom = height - textH - 4f * d
            val max = maxOf(days.maxOrNull() ?: 1L, usual, 1L).toFloat()
            val w = 22f * d
            val gap = 9f * d
            p.textSize = 10.5f * d
            p.textAlign = Paint.Align.CENTER
            for (i in 0 until 7) {
                val x = i * (w + gap)
                val h = ((bottom - top) * days[i] / max).coerceAtLeast(2f * d)
                r.set(x, bottom - h, x + w, bottom)
                p.style = Paint.Style.FILL
                p.color = if (i == 6) today else bar
                canvas.drawRoundRect(r, 3f * d, 3f * d, p)
                p.color = label
                canvas.drawText(letters[i], x + w / 2f, height - 4f * d, p)
            }
            val y = bottom - (bottom - top) * usual / max
            p.color = line
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f * d
            p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f * d, 3f * d), 0f)
            canvas.drawLine(0f, y, 7 * (w + gap) - gap, y, p)
            p.pathEffect = null
        }
    }

    /** A thin rounded bar: track plus the filled part. */
    private class Bar(ctx: android.content.Context, val fraction: Float, val fill: Int, val track: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        override fun onDraw(canvas: Canvas) {
            val h = 3f * resources.displayMetrics.density
            val y = (height - h) / 2f
            r.set(0f, y, width.toFloat(), y + h)
            p.color = track
            canvas.drawRoundRect(r, h / 2, h / 2, p)
            r.right = width * fraction.coerceIn(0.02f, 1f)
            p.color = fill
            canvas.drawRoundRect(r, h / 2, h / 2, p)
        }
    }
}
