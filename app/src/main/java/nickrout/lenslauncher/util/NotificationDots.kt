package nickrout.lenslauncher.util

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings as AndroidSettings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Notification dots (Settings > Home > Notification dots, off by default): a small terracotta dot on apps that have
 * notifications waiting. Needs Notification access, which only the user can grant. Pollex only keeps the set of
 * package names with clearable notifications; it never stores or shows their content.
 */
object NotificationDots {

    @Volatile private var packages: Set<String> = emptySet()
    @Volatile var enabled: Boolean = false
    private val listeners = CopyOnWriteArrayList<Runnable>()

    @JvmStatic
    fun has(packageName: String): Boolean = enabled && packageName in packages

    @JvmStatic
    fun addListener(r: Runnable) { listeners.add(r) }

    @JvmStatic
    fun removeListener(r: Runnable) { listeners.remove(r) }

    @JvmStatic
    fun hasAccess(context: Context): Boolean {
        val flat = AndroidSettings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(context, PollexNotificationListener::class.java).flattenToString()
        return flat.split(':').any { it == me }
    }

    internal fun update(active: Array<StatusBarNotification>?) {
        packages = active.orEmpty()
            .filter { it.isClearable && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .map { it.packageName }
            .toSet()
        for (l in listeners) l.run()
    }
}

/**
 * Listens for notifications to know WHICH apps have some (for the dots), and, during focus hours set to Firm or
 * Strict, snoozes notifications from focus apps until focus ends (Android brings them back by itself then).
 * It never reads or stores their content.
 */
class PollexNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        holdAll()
        refresh()
    }
    override fun onListenerDisconnected() = NotificationDots.update(null) // access revoked: no stale dots
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) hold(sbn)
        refresh()
    }

    private fun hold(sbn: StatusBarNotification) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O || !sbn.isClearable) return
        val cat = sbn.notification.category
        if (cat == Notification.CATEGORY_CALL || cat == Notification.CATEGORY_ALARM) return // never hold calls or alarms
        val s = Settings(this)
        if (!FocusHours.holdsNotifications(s) || sbn.packageName !in FocusHours.apps(s)) return
        if (FocusHours.hasPass(sbn.packageName)) return // you opened it anyway: its notifications are fine meanwhile
        try {
            snoozeNotification(sbn.key, FocusHours.msToEnd(s))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Focus just started (or access was just granted): snooze what focus apps already have showing. */
    private fun holdAll() {
        try {
            activeNotifications?.forEach { hold(it) }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    companion object {
        @Volatile private var instance: PollexNotificationListener? = null

        @JvmStatic
        fun holdNow() {
            instance?.holdAll()
        }

        /** Emergency unlock: bring back what was held (a near-instant snooze re-posts it). */
        @JvmStatic
        fun releaseHeld() {
            val l = instance ?: return
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return
            try {
                val apps = FocusHours.apps(Settings(l))
                l.snoozedNotifications?.filter { it.packageName in apps }?.forEach { l.snoozeNotification(it.key, 1L) }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        try {
            NotificationDots.update(activeNotifications)
        } catch (e: Exception) {
            e.printStackTrace() // not connected yet
        }
    }
}
