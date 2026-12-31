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
 * package names with clearable notifications, and with Suggestions on when they came; it never stores their content.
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

    // ---- Read it without opening it (Settings › Home): only while that is on, only in memory, never saved or sent

    /** The newest message waiting in an app: who or what it is from, what it says, and how many there are. */
    class Note(@JvmField val title: String, @JvmField val text: String, @JvmField val count: Int)

    @Volatile private var notes: Map<String, Note> = emptyMap()

    @JvmStatic
    fun note(packageName: String): Note? = if (enabled) notes[packageName] else null

    internal fun read(active: List<StatusBarNotification>): Map<String, Note> = active
        .filter { it.notification.visibility != Notification.VISIBILITY_SECRET }
        .groupBy { it.packageName }
        .mapNotNull { (pkg, all) -> newest(all.maxByOrNull { it.postTime } ?: return@mapNotNull null, all.size)?.let { pkg to it } }.toMap()

    private fun newest(sbn: StatusBarNotification, waiting: Int): Note? {
        val n = sbn.notification
        // a chat: its last message, with who wrote it
        val chat = try { androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) } catch (e: Exception) { null }
        val last = chat?.messages?.lastOrNull()
        val title = (chat?.conversationTitle ?: last?.person?.name ?: n.extras.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim().orEmpty()
        val said = (last?.text ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        val who = last?.person?.name?.toString()?.trim()
        val text = if (chat?.conversationTitle != null && !who.isNullOrEmpty() && said.isNotEmpty()) "$who: $said" else said
        if (title.isEmpty() && text.isEmpty()) return null
        return Note(title.take(80), text.replace(Regex("\\s+"), " ").take(400), waiting)
    }

    internal fun update(active: Array<StatusBarNotification>?, peek: Boolean = false) {
        val waiting = active.orEmpty().filter { it.isClearable && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
        notes = if (peek) try { read(waiting) } catch (e: Exception) { emptyMap() } else emptyMap()
        packages = waiting.map { it.packageName }.toSet()
        for (l in listeners) l.run()
    }
}

/**
 * Listens for notifications to know WHICH apps have some (for the dots), and, during focus hours set to Firm or
 * Strict, snoozes notifications from focus apps until focus ends (Android brings them back by itself then).
 * It reads what they say only while Read a message without opening it is on, and then keeps just the newest one of each app
 * in memory. For suggestions it passes on which app has something new and when, which stays on the phone. Nothing is sent.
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
        // for the green ring: that something new came in, never what
        if (sbn != null && sbn.isClearable && (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0) Suggestions.noteNew(this, sbn.packageName)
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

        /** Read a message without opening it was switched: read them now, or forget them now. */
        @JvmStatic
        fun peekChanged() {
            instance?.refresh() ?: NotificationDots.update(null)
        }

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
            NotificationDots.update(activeNotifications, Settings(this).let { it.getBoolean(Settings.KEY_PEEK) && it.getBoolean(Settings.KEY_NOTIFICATION_DOTS) })
        } catch (e: Exception) {
            e.printStackTrace() // not connected yet
        }
    }
}
