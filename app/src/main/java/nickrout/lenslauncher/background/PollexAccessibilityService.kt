package nickrout.lenslauncher.background

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Used for two gesture-pad actions (lock the screen, pull down notifications) and, only while focus hours are set to
 * Firm or Strict, to notice which app comes to the front so a focus app opened from outside home still meets the pause.
 * It never reads screen content (no window content in the config); the focus watch only looks at the package name of
 * window changes, and is switched on and off at runtime (see [refreshWatch]).
 * Using Accessibility instead of Device Admin keeps fingerprint unlock working after a lock.
 */
class PollexAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        applyWatch()
        // (re)connected after an update, a reboot or a restart of the service: an app opened in the gap sent its
        // window change before anyone listened, so look at what is on screen now instead of waiting for the next one
        if (watching) handler.postDelayed(recheck, 500L)
    }

    private var watching = false

    private fun applyWatch() {
        val want = nickrout.lenslauncher.util.FocusHours.watches(nickrout.lenslauncher.util.Settings(this))
        if (want == watching && serviceInfo != null) return
        val info = serviceInfo ?: return
        info.eventTypes = if (want) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_ANNOUNCEMENT
            else AccessibilityEvent.TYPE_ANNOUNCEMENT
        info.notificationTimeout = if (want) 100 else 1000
        serviceInfo = info
        watching = want
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var current: String? = null
    private val recheck = Runnable { check() }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!watching || event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // the notification shade, the keyboard and our own pause screen sit over an app without replacing it
        // (only the pause itself: home and settings are ours too, and going home from the pause must count as home)
        val overlay = pkg == "com.android.systemui" || pkg == imePackage() ||
            pkg == packageName && event.className?.toString()?.endsWith("FocusPauseActivity") == true
        if (!overlay) current = pkg
        handler.removeCallbacks(recheck)
        if (pkg == packageName && !overlay) return // home
        // window events within the notification timeout are merged and only the last arrives, so an app's own event can
        // be lost behind a status bar one: every event, overlays too, means "look at what is in front now"
        handler.postDelayed(recheck, 300L) // let the usage log catch up with the switch
    }

    private fun imePackage(): String? = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        ?.substringBefore('/')

    private var lastInterestingAt = 0L

    /** A focus app (while focus hours are on) or an app with a daily limit. */
    private fun interesting(pkg: String): Boolean {
        val s = nickrout.lenslauncher.util.Settings(this)
        return (s.getBoolean(nickrout.lenslauncher.util.Settings.KEY_FOCUS) && pkg in nickrout.lenslauncher.util.FocusHours.apps(s))
            || pkg in nickrout.lenslauncher.util.FocusHours.limits(s)
    }

    /**
     * Pause the app on screen if it should be paused now; otherwise look again when that could change (a limit runs
     * out, a break ends), and at least every minute while a held-back app may be open (window events can be missed,
     * so the app on screen comes from the usage log when it can).
     */
    private fun check() {
        handler.removeCallbacks(recheck)
        if (!watching) return
        val power = getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        if (!power.isInteractive) { handler.postDelayed(recheck, 30_000L); return } // screen off: look again later
        val fg = nickrout.lenslauncher.util.SystemUsage.foreground(this)
        // the usage log can lag a fresh switch: then trust the window event
        val pkg = (if (fg == null || (fg == packageName && current != packageName)) current else fg) ?: return
        if (pkg == packageName) return // home or our own screens: nothing to watch
        if (nickrout.lenslauncher.ui.FocusPauseActivity.showingFor == pkg) return
        if (interesting(pkg)) {
            lastInterestingAt = System.currentTimeMillis()
            if (nickrout.lenslauncher.util.FocusHours.blocks(this, pkg)) {
                try {
                    startActivity(android.content.Intent(this, nickrout.lenslauncher.ui.FocusPauseActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(nickrout.lenslauncher.ui.FocusPauseActivity.EXTRA_PACKAGE, pkg))
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                return
            }
            val wait = nickrout.lenslauncher.util.FocusHours.msUntilBlocked(this, pkg)
            handler.postDelayed(recheck, if (wait > 0) minOf(wait, 60_000L) else 60_000L)
        } else if (System.currentTimeMillis() - lastInterestingAt < 10 * 60_000L) {
            // something sits over a held-back app (a dialog, a sheet): look again soon
            handler.postDelayed(recheck, 20_000L)
        }
    }

    override fun onInterrupt() {}

    companion object {
        @Volatile
        private var instance: PollexAccessibilityService? = null

        /** Focus settings changed (or focus started): turn the app-switch watch on or off to match. */
        @JvmStatic
        fun refreshWatch() {
            instance?.applyWatch()
        }

        /** True if the user turned the service on and it is running. */
        @JvmStatic
        fun isRunning(): Boolean = instance != null

        /** Is it switched on in system settings (even if not connected yet)? */
        @JvmStatic
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return enabled.split(':').any { it.endsWith(PollexAccessibilityService::class.java.name) &&
                it.startsWith(context.packageName) }
        }

        /** Switches the service off in Android's settings. The only way back on is there. False when it is not running. */
        @JvmStatic
        fun turnOff(): Boolean {
            val s = instance ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
            s.disableSelf()
            return true
        }

        @JvmStatic
        fun lockScreen(): Boolean {
            val s = instance ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }

        @JvmStatic
        fun openNotifications(): Boolean {
            val s = instance ?: return false
            return s.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        }
    }
}
