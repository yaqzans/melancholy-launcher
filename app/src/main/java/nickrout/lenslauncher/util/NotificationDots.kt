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

/** Listens for notifications only to know WHICH apps have some (for the dots). */
class PollexNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() = refresh()
    override fun onListenerDisconnected() = NotificationDots.update(null) // access revoked: no stale dots
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        try {
            NotificationDots.update(activeNotifications)
        } catch (e: Exception) {
            e.printStackTrace() // not connected yet
        }
    }
}
