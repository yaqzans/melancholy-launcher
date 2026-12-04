package nickrout.lenslauncher.background

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Only used for two gesture-pad actions: lock the screen and pull down notifications.
 * It reads no screen content (no event types, no window content in the config) and does nothing else.
 * Using Accessibility instead of Device Admin keeps fingerprint unlock working after a lock.
 */
class PollexAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    companion object {
        @Volatile
        private var instance: PollexAccessibilityService? = null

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
