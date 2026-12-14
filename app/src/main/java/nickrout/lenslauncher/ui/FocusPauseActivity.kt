package nickrout.lenslauncher.ui

import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.AppUtil
import nickrout.lenslauncher.util.FocusHours
import nickrout.lenslauncher.util.Settings

/**
 * The pause before a held-back app opens (mockups focus-mode.png and focus-mode-2.png).
 * A sheet over a dimmed screen. "Back to home" is always the big button. The other ways on depend on why the app is
 * held back and how strict focus is:
 *  - focus hours: take a break (with a nudge to spend it away from the screen), hold to open anyway (Soft 3 s, Firm
 *    longer each time), or the focus code (Strict), with a slow emergency unlock under the code pad;
 *  - a used-up daily limit: hold for 5 more minutes (Firm: once a day; Strict: the code).
 * Started by the launcher (with the component to open) or by the accessibility watch when a held-back app came to the
 * front from somewhere else (no component: the app is right behind this screen, so "open" just steps aside).
 */
class FocusPauseActivity : androidx.appcompat.app.AppCompatActivity() {

    companion object {
        const val EXTRA_PACKAGE = "pkg"
        const val EXTRA_NAME = "name"
        @Volatile @JvmStatic var showingFor: String? = null
        private const val EMERGENCY_WAIT_S = 60
    }

    private var pkg: String = ""
    private var component: String? = null
    private var hold: ValueAnimator? = null
    private lateinit var root: FrameLayout
    private lateinit var scroll: android.widget.ScrollView
    private lateinit var holder: FrameLayout // inside the scroll: holds the sheet at its bottom
    private var current: View? = null // the sheet showing now
    private lateinit var settings: Settings
    private var reason = FocusHours.REASON_FOCUS
    private var countdown: Runnable? = null
    private val loops = mutableListOf<ValueAnimator>() // endless animations on the current sheet, stopped when it goes
    private var leaving = false
    private var swapping = false
    // a new sheet ignores taps while it rises: a quick second tap would otherwise land on whatever button took the
    // place of the one just tapped (after "Take a break", that is "Spend it on X", which skips the nudge)
    private var readyAt = 0L
    private fun ready() = android.os.SystemClock.uptimeMillis() >= readyAt
    private var unlocked = false // the right code is in: the keys stop while the dots light up

    private val dp get() = resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        // the launcher's own Light or dark setting, like every other screen of it (not the phone's)
        delegate.localNightMode = Settings(this).nightMode
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: run { finish(); return }
        component = intent.getStringExtra(EXTRA_NAME)
        settings = Settings(this)
        reason = FocusHours.reason(this, pkg).takeIf { it != FocusHours.REASON_NONE } ?: run { proceed(); return }
        showingFor = pkg
        root = FrameLayout(this)
        // over another app: hide it better than over home (the window dim alone lets it show through)
        if (component == null) {
            val shade = ColorDrawable(0xB0000000.toInt()).apply { alpha = 0 }
            root.background = shade
            ObjectAnimator.ofInt(shade, "alpha", 0, 255).setDuration(220).start()
        }
        root.setOnClickListener { } // taps outside the sheet do nothing
        // a small screen or big text can make the code pad taller than the screen: then the sheet scrolls
        scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        holder = FrameLayout(this)
        scroll.addView(holder, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        showMain()
    }

    override fun onPause() {
        super.onPause()
        // the emergency wait only counts while you stay on it
        countdown?.let { root.removeCallbacks(it); countdown = null; if (!isFinishing) showMain() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // a pause for another app while this one is up: show that one instead
        if (intent.getStringExtra(EXTRA_PACKAGE) != pkg) { setIntent(intent); recreate() }
    }

    override fun onDestroy() {
        if (pkg.isNotEmpty() && showingFor == pkg) showingFor = null
        hold?.cancel()
        stopLoops()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goHome()

    private fun goHome() = leave(down = true) {
        // never back into the app: straight to home
        startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    /** Open the app now (a pass, a break or an unlock has been granted). */
    private fun proceed() {
        val go = {
            val c = component
            if (c != null) AppUtil.launchComponent(this, pkg, c, null, null)
            finish() // without a component the app is right behind this screen
            overridePendingTransition(0, android.R.anim.fade_out)
        }
        if (::root.isInitialized) leave(down = false, then = go) else go()
    }

    /**
     * The sheet goes before the screen does: down and away for home, up and out of the way for the app. Timed by the
     * clock rather than the animation, so it still leaves with animations switched off.
     */
    private fun leave(down: Boolean, then: () -> Unit) {
        if (leaving) return
        leaving = true
        countdown?.let { root.removeCallbacks(it); countdown = null }
        current?.animate()?.translationY((if (down) 40 else -16) * dp)?.alpha(0f)?.setDuration(150)
            ?.setInterpolator(AccelerateInterpolator())?.start()
        // the shade lifts only when the app is next; going home it stays until home covers it
        if (!down) (root.background as? ColorDrawable)?.let { ObjectAnimator.ofInt(it, "alpha", 255, 0).setDuration(150).start() }
        root.postDelayed({ if (!isDestroyed) then() }, 150)
    }

    /** Step to another screen of the pause: the old sheet fades down, then the new one rises. */
    private fun swap(next: () -> Unit) {
        val old = current
        if (old == null) { next(); return }
        if (swapping || leaving) return
        swapping = true
        old.animate().alpha(0f).translationY(20 * dp).setDuration(130).setInterpolator(AccelerateInterpolator()).start()
        root.postDelayed({
            swapping = false
            if (leaving || isFinishing || isDestroyed) return@postDelayed
            // left mid-swap (home, power): come back to the pause itself, never to a half-run emergency minute
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) next() else showMain()
        }, 130)
    }

    private fun stopLoops() { loops.forEach { it.cancel() }; loops.clear() }

    /** A soft give under the finger, for anything tappable on the sheet. */
    @SuppressLint("ClickableViewAccessibility")
    private fun <T : View> T.pressable(): T {
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setStartDelay(0).setDuration(70).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(180).setInterpolator(OvershootInterpolator(3f)).start()
            }
            false
        }
        return this
    }

    /** A quick sideways shake that dies down: no. */
    private fun shake(v: View, amp: Float = 12f, then: (() -> Unit)? = null) {
        ObjectAnimator.ofFloat(v, "translationX", 0f, amp * dp, -amp * 0.8f * dp, amp * 0.55f * dp, -amp * 0.3f * dp, 0f)
            .setDuration(360).apply {
                if (then != null) addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(a: android.animation.Animator) = then()
                })
            }.start()
    }

    private fun openAnyway() {
        if (leaving || isDestroyed) return // already on the way out: no pass, no counted open
        if (reason == FocusHours.REASON_LIMIT) {
            FocusHours.recordExtra(this, pkg)
            FocusHours.grantPassFor(pkg, 5 * 60_000L)
        } else {
            FocusHours.grantPass(pkg)
            FocusHours.recordOpen(this)
        }
        proceed()
    }

    // ---- colours and small builders
    private val ink get() = ContextCompat.getColor(this, R.color.panelInk)
    private val mute get() = ContextCompat.getColor(this, R.color.panelMute)
    private val card get() = ContextCompat.getColor(this, R.color.panelCard)
    private val accent get() = ContextCompat.getColor(this, R.color.brandAccent)
    private fun faint(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

    private fun label(): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    private fun text(s: CharSequence, size: Float, color: Int, light: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        if (light) typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
    }

    private fun button(s: CharSequence, style: Int, onClick: () -> Unit) = text(s, 15f, if (style == 0) card else if (style == 1) ink else mute).apply {
        background = GradientDrawable().apply {
            cornerRadius = 24 * dp
            when (style) {
                0 -> setColor(ink)
                1 -> { setColor(Color.TRANSPARENT); setStroke(px(1f), faint(mute, 0x80)) }
                else -> setColor(Color.TRANSPARENT)
            }
        }
        setPadding(0, px(13f), 0, px(13f))
        setOnClickListener { if (ready() && !leaving) onClick() }
        pressable()
    }

    private fun full() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = px(10f) }

    /** A fresh sheet at the bottom, sliding up. */
    private fun sheet(): LinearLayout {
        readyAt = android.os.SystemClock.uptimeMillis() + 350
        stopLoops()
        holder.removeAllViews()
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply { cornerRadius = 26 * dp; setColor(card) }
            setPadding(px(20f), px(22f), px(20f), px(16f))
            isClickable = true
        }
        holder.addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM).apply { setMargins(px(12f), px(12f), px(12f), px(16f) + navBarHeight()) })
        current = sheet
        // if it scrolls, start with the buttons in view (after this sheet's own layout, not the last one's)
        sheet.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                v.removeOnLayoutChangeListener(this)
                scroll.post { scroll.scrollTo(0, holder.height) }
            }
        })
        sheet.translationY = 60 * dp
        sheet.alpha = 0f
        sheet.animate().translationY(0f).alpha(1f).setDuration(260).setInterpolator(DecelerateInterpolator(1.6f)).start()
        // what's on the sheet follows it up a moment later, one line after another
        sheet.post {
            for (i in 0 until sheet.childCount) {
                val c = sheet.getChildAt(i)
                val a = c.alpha // keep what was dimmed on purpose (a locked button) dimmed
                c.alpha = 0f
                c.translationY = 14 * dp
                c.animate().alpha(a).translationY(0f).setStartDelay(70L + i * 30L).setDuration(240)
                    .setInterpolator(DecelerateInterpolator(1.4f)).start()
            }
        }
        return sheet
    }

    private fun icon(sheet: LinearLayout) {
        try {
            val v = ImageView(this).apply { setImageDrawable(packageManager.getApplicationIcon(pkg)) }
            sheet.addView(v, LinearLayout.LayoutParams(px(52f), px(52f)))
            v.scaleX = 0.6f; v.scaleY = 0.6f
            // its own animator: the stagger's animate() on the same view would cut this short
            ObjectAnimator.ofPropertyValuesHolder(v,
                android.animation.PropertyValuesHolder.ofFloat("scaleX", 0.6f, 1f),
                android.animation.PropertyValuesHolder.ofFloat("scaleY", 0.6f, 1f)).apply {
                startDelay = 90; duration = 380; interpolator = OvershootInterpolator(2.2f); start()
            }
        } catch (e: Exception) { }
    }

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun duration(min: Int): String =
        if (min % 60 == 0) getString(R.string.limit_hours, min / 60) else if (min > 60) getString(R.string.limit_hours_minutes, min / 60, min % 60)
        else getString(R.string.limit_minutes, min)

    // ---- step 1: the pause
    private fun showMain() {
        val sheet = sheet()
        icon(sheet)
        val name = label()
        val strict = FocusHours.strength(settings) == FocusHours.STRICT && FocusHours.hasCode(settings)
        val until = FocusHours.endText(this)
        val title: String
        val sub: String
        if (reason == FocusHours.REASON_LIMIT) {
            val week = pkg in FocusHours.weekly(settings)
            title = getString(if (week) R.string.limit_reached_title_week else R.string.limit_reached_title,
                duration(FocusHours.limits(settings)[pkg] ?: 0), name)
            sub = getString(when {
                week && strict -> R.string.limit_reached_code_week
                week -> R.string.limit_reached_sub_week
                strict -> R.string.limit_reached_code
                else -> R.string.limit_reached_sub
            })
        } else {
            val opens = FocusHours.opens(this)
            title = when {
                FocusHours.breakJustEnded(settings) -> getString(R.string.focus_break_over)
                strict -> getString(R.string.focus_pause_locked_short, until)
                else -> getString(R.string.focus_pause_title, until)
            }
            sub = when {
                FocusHours.breakJustEnded(settings) -> getString(R.string.focus_break_over_sub, until)
                strict -> getString(R.string.focus_pause_code_for, name)
                opens > 0 && FocusHours.strength(settings) >= FocusHours.FIRM ->
                    resources.getQuantityString(R.plurals.focus_pause_opens, opens, opens, FocusHours.holdSeconds(this))
                else -> getString(R.string.focus_pause_sub, name)
            }
        }
        sheet.addView(text(title, 21f, ink, true).apply { setPadding(0, px(12f), 0, 0) })
        sheet.addView(text(sub, 13f, mute).apply { setPadding(0, px(6f), 0, px(4f)) })

        if (strict) addCodePad(sheet)
        sheet.addView(button(getString(R.string.focus_pause_back), 0) { goHome() }, full().apply { topMargin = px(14f) })

        if (reason == FocusHours.REASON_FOCUS) {
            val left = FocusHours.breaksLeft(this)
            if (left != 0) {
                val mins = FocusHours.breakMinutes(settings)
                val label = if (left < 0) getString(R.string.focus_break_take, mins)
                    else getString(R.string.focus_break_take_left, mins, left)
                sheet.addView(button(label, 1) { swap { showBreak() } }, full())
            }
            if (!strict) {
                val secs = FocusHours.holdSeconds(this)
                sheet.addView(HoldButton(getString(R.string.focus_pause_hold, secs), secs * 1000L) { openAnyway() },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)).apply { topMargin = px(10f) })
            } else {
                sheet.addView(button(getString(R.string.focus_emergency_link), 2) { swap { showEmergency() } }, full().apply { topMargin = px(2f) })
            }
        } else if (!strict) {
            val firm = FocusHours.strength(settings) == FocusHours.FIRM
            if (!firm || !FocusHours.extraUsed(this, pkg)) {
                val secs = if (firm) 6 else 3
                val caption = getString(if (firm) R.string.limit_more_once else R.string.limit_more, secs)
                sheet.addView(HoldButton(caption, secs * 1000L) { openAnyway() },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)).apply { topMargin = px(10f) })
            }
        }
    }

    // ---- step 2: a break, with a nudge to spend it away from the screen
    private fun showBreak() {
        val sheet = sheet()
        val mins = FocusHours.breakMinutes(settings)
        val big = text("$mins:00", 34f, ink, true)
        sheet.addView(big)
        // the number breathes slowly: a cue to slow down, not a countdown
        loops += ObjectAnimator.ofPropertyValuesHolder(big,
            android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.07f),
            android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.07f)).apply {
            duration = 2400
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            startDelay = 500
            start()
        }
        sheet.addView(text(getString(R.string.focus_break_minutes), 12f, mute))
        sheet.addView(text(getString(R.string.focus_break_title), 21f, ink, true).apply { setPadding(0, px(14f), 0, 0) })
        sheet.addView(text(getString(R.string.focus_break_sub, label()), 13f, mute).apply { setPadding(px(8f), px(6f), px(8f), px(10f)) })
        val ideas = resources.getStringArray(R.array.focus_break_ideas)
        var picked: TextView? = null
        val start = button(getString(R.string.focus_break_start), 0) {
            FocusHours.startBreak(this)
            Toast.makeText(this, getString(R.string.focus_break_started, picked?.tag as? String ?: getString(R.string.focus_break_enjoy)),
                Toast.LENGTH_LONG).show()
            goHome()
        }
        // two rows of idea chips
        for (r in 0 until 2) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
            for (i in r * 2 until minOf(ideas.size, r * 2 + 2)) {
                val parts = ideas[i].split('|')
                val chip = text(parts[0], 13f, ink).apply {
                    tag = parts.getOrElse(1) { parts[0] }
                    setPadding(px(14f), px(8f), px(14f), px(8f))
                    background = GradientDrawable().apply { cornerRadius = 18 * dp; setColor(faint(ink, 0x18)) }
                }
                chip.setOnClickListener {
                    if (picked == chip || !ready() || leaving) return@setOnClickListener
                    picked?.let { tint(it, accent, faint(ink, 0x18), Color.WHITE, ink) }
                    tint(chip, faint(ink, 0x18), accent, ink, Color.WHITE)
                    chip.scaleX = 0.9f; chip.scaleY = 0.9f
                    chip.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(OvershootInterpolator(3f)).start()
                    picked = chip
                }
                row.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(px(4f), px(4f), px(4f), px(4f)) })
            }
            sheet.addView(row)
        }
        sheet.addView(start, full().apply { topMargin = px(16f) })
        sheet.addView(button(getString(R.string.focus_break_spend, label()), 1) {
            FocusHours.startBreak(this)
            proceed()
        }, full())
        sheet.addView(button(getString(R.string.focus_break_back), 2) { swap { showMain() } }, full().apply { topMargin = px(2f) })
    }

    // ---- step 3 (Strict): emergency unlock, slow on purpose: a minute on this screen, then one sentence
    private fun showEmergency() {
        val sheet = sheet()
        val clock = text("1:00", 34f, ink, true)
        sheet.addView(clock)
        sheet.addView(text(getString(R.string.focus_emergency_title), 21f, ink, true).apply { setPadding(0, px(12f), 0, 0) })
        sheet.addView(text(getString(R.string.focus_emergency_sub, FocusHours.endText(this)), 13f, mute)
            .apply { setPadding(px(8f), px(6f), px(8f), px(10f)) })
        val phrase = getString(R.string.focus_emergency_phrase)
        val field = EditText(this).apply {
            hint = phrase
            setTextColor(ink)
            setHintTextColor(faint(mute, 0xA0))
            gravity = Gravity.CENTER
            isEnabled = false
            textSize = 15f
            alpha = 0.5f
        }
        sheet.addView(field, full())
        val unlock = button(getString(R.string.focus_emergency_unlock), 1) {
            FocusHours.emergencyOff(this)
            nickrout.lenslauncher.util.PollexNotificationListener.releaseHeld() // what waited comes back now
            proceed()
        }.apply { isEnabled = false; alpha = 0.4f }
        sheet.addView(unlock, full())
        sheet.addView(button(getString(R.string.focus_emergency_cancel), 0) { goHome() }, full())
        field.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        field.isSingleLine = true
        field.setOnEditorActionListener { _, _, _ ->
            if (unlock.isEnabled) unlock.performClick()
            true
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val ok = s.toString().trim().equals(phrase, ignoreCase = true)
                if (ok == unlock.isEnabled) return
                unlock.isEnabled = ok
                unlock.animate().alpha(if (ok) 1f else 0.4f).setStartDelay(0).setDuration(200).start()
                if (ok) {
                    unlock.scaleX = 0.94f; unlock.scaleY = 0.94f
                    unlock.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(320).setInterpolator(OvershootInterpolator(3f)).start()
                }
            }
        })
        var left = EMERGENCY_WAIT_S
        val tick = object : Runnable {
            override fun run() {
                left--
                clock.text = "%d:%02d".format(left / 60, left % 60)
                clock.alpha = 0.55f
                clock.animate().alpha(1f).setStartDelay(0).setDuration(380).start()
                if (left <= 0) {
                    countdown = null
                    ValueAnimator.ofObject(ArgbEvaluator(), ink, accent).apply {
                        duration = 500
                        addUpdateListener { clock.setTextColor(it.animatedValue as Int) }
                        start()
                    }
                    clock.scaleX = 1.12f; clock.scaleY = 1.12f
                    clock.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(420).setInterpolator(OvershootInterpolator(2f)).start()
                    field.isEnabled = true
                    field.animate().alpha(1f).setStartDelay(0).setDuration(300).start()
                    field.requestFocus()
                    // the keyboard comes up by itself: the minute is over, the line is the next step
                    (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                        .showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                } else root.postDelayed(this, 1000L)
            }
        }
        countdown = tick
        root.postDelayed(tick, 1000L)
    }

    /** Fade a chip from one colour pair to another. */
    private fun tint(v: TextView, fromBg: Int, toBg: Int, fromInk: Int, toInk: Int) {
        val bg = GradientDrawable().apply { cornerRadius = 18 * dp; setColor(fromBg) }
        v.background = bg
        val ev = ArgbEvaluator()
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            addUpdateListener {
                val f = it.animatedFraction
                bg.setColor(ev.evaluate(f, fromBg, toBg) as Int)
                v.setTextColor(ev.evaluate(f, fromInk, toInk) as Int)
            }
            start()
        }
    }

    // ---- Strict: four digit code
    private fun addCodePad(sheet: LinearLayout) {
        val typed = StringBuilder()
        val dots = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, px(8f), 0, px(6f)) }
        val dotViews = List(4) { View(this) }
        fun paintDots(error: Boolean = false) {
            dotViews.forEachIndexed { i, v ->
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (i < typed.length || error) setColor(if (error) accent else ink)
                    else { setColor(Color.TRANSPARENT); setStroke(px(1.5f), mute) }
                }
            }
        }
        dotViews.forEach { dots.addView(it, LinearLayout.LayoutParams(px(11f), px(11f)).apply { setMargins(px(7f), 0, px(7f), 0) }) }
        paintDots()
        sheet.addView(dots)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
        var row: LinearLayout? = null
        keys.forEachIndexed { i, k ->
            if (i % 3 == 0) {
                row = LinearLayout(this).apply { gravity = Gravity.CENTER }
                sheet.addView(row)
            }
            val key = text(k, 20f, ink, true).apply {
                if (k.isNotEmpty()) background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(faint(ink, 0x14)) }
                if (k == "⌫") contentDescription = getString(R.string.focus_code_delete)
                if (k.isNotEmpty()) pressable()
                setOnClickListener {
                    if (k.isEmpty() || leaving || unlocked || !ready()) return@setOnClickListener
                    if (k == "⌫") { if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1); paintDots(); return@setOnClickListener }
                    if (typed.length < 4) typed.append(k)
                    paintDots()
                    dotViews[typed.length - 1].apply {
                        scaleX = 0.3f; scaleY = 0.3f
                        animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(3f)).start()
                    }
                    if (typed.length == 4) {
                        if (FocusHours.codeAttempt(settings, typed.toString())) {
                            unlocked = true
                            // right: the dots light up together, then the way opens
                            dotViews.forEachIndexed { i, d ->
                                d.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
                                d.animate().scaleX(1.35f).scaleY(1.35f).setStartDelay(i * 40L).setDuration(140).withEndAction {
                                    d.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(160).start()
                                }.start()
                            }
                            root.postDelayed({ if (!isDestroyed) openAnyway() }, 260)
                        } else {
                            val wait = FocusHours.codeWaitMs()
                            if (wait > 0) Toast.makeText(this@FocusPauseActivity,
                                getString(R.string.focus_code_wait, ((wait + 999) / 1000).toInt()), Toast.LENGTH_SHORT).show()
                            typed.setLength(0)
                            paintDots(true)
                            dots.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30)
                                android.view.HapticFeedbackConstants.REJECT else android.view.HapticFeedbackConstants.LONG_PRESS)
                            shake(dots) { paintDots() }
                        }
                    }
                }
            }
            row!!.addView(key, LinearLayout.LayoutParams(px(58f), px(58f)).apply { setMargins(px(10f), px(4f), px(10f), px(4f)) })
        }
    }

    // ---- hold to go on: fills while held, acts when full, empties if let go early
    @SuppressLint("ViewConstructor")
    private inner class HoldButton(private val caption: String, private val ms: Long, private val done: () -> Unit) :
        View(this@FocusPauseActivity) {
        private var p = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()

        init {
            contentDescription = caption
            isClickable = true
        }

        override fun onDraw(canvas: Canvas) {
            val rad = height / 2f
            r.set(dp, dp, width - dp, height - dp)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp; paint.color = faint(mute, 0x80)
            canvas.drawRoundRect(r, rad, rad, paint)
            if (p > 0f) {
                canvas.save()
                canvas.clipRect(0f, 0f, width * p, height.toFloat())
                paint.style = Paint.Style.FILL; paint.color = faint(accent, 0x40)
                canvas.drawRoundRect(r, rad, rad, paint)
                canvas.restore()
            }
            paint.style = Paint.Style.FILL; paint.color = mute; paint.textSize = 14 * resources.displayMetrics.scaledDensity
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(caption, width / 2f, height / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
        }

        // the hold is timed by the clock, not the animation (animations can be off, which would make it instant)
        private var startedAt = 0L
        private var fired = false
        private var holding = false
        private val finish = Runnable {
            fired = true
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            p = 1f; invalidate()
            animate().scaleX(1.03f).scaleY(1.03f).setStartDelay(0).setDuration(90).withEndAction {
                animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }.start()
            done()
        }

        private fun begin() {
            if (fired || leaving) return
            holding = true
            animate().scaleX(0.98f).scaleY(0.98f).setStartDelay(0).setDuration(90).start()
            startedAt = android.os.SystemClock.uptimeMillis() - (p * ms).toLong()
            val left = ms - (android.os.SystemClock.uptimeMillis() - startedAt)
            removeCallbacks(finish)
            postDelayed(finish, maxOf(0L, left))
            hold?.cancel()
            hold = ValueAnimator.ofFloat(p, 1f).apply {
                duration = maxOf(0L, left)
                interpolator = LinearInterpolator()
                addUpdateListener { p = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        private fun release() {
            if (fired || !holding) return
            holding = false
            removeCallbacks(finish)
            hold?.cancel()
            p = minOf(1f, (android.os.SystemClock.uptimeMillis() - startedAt).toFloat() / ms)
            animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(160).start()
            if (p < 1f) shake(this, 4f) // let go too soon: a small no, the fill drains back
            hold = ValueAnimator.ofFloat(p, 0f).apply {
                duration = (p * 400).toLong()
                addUpdateListener { p = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        // TalkBack: a double tap starts the same timed hold, which then finishes by itself
        override fun performClick(): Boolean {
            super.performClick()
            begin()
            return true
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> begin()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
            }
            return true
        }
    }
}
