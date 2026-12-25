package nickrout.lenslauncher.ui

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Build
import android.os.Process

/** App shortcuts (Android 7.1+). Only the default launcher may read and start them, which Pollex is. */
object AppShortcuts {

    @JvmStatic
    fun forPackage(context: Context, pkg: String): List<ShortcutInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return emptyList()
        return try {
            val la = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            if (!la.hasShortcutHostPermission()) return emptyList()
            val q = LauncherApps.ShortcutQuery()
                .setPackage(pkg)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            (la.getShortcuts(q, Process.myUserHandle()) ?: emptyList())
                .filter { it.isEnabled }
                .sortedBy { it.rank }
                .take(4)
        } catch (e: Exception) {
            e.printStackTrace() // not the default launcher, or the app's shortcuts are unavailable
            emptyList()
        }
    }

    /** One of its shortcuts by the app's own name for it, or null when it is not there any more. */
    @JvmStatic
    fun byId(context: Context, pkg: String, id: String): ShortcutInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return null
        return try {
            val la = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            if (!la.hasShortcutHostPermission()) return null
            la.getShortcuts(LauncherApps.ShortcutQuery().setPackage(pkg).setShortcutIds(listOf(id)).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED), Process.myUserHandle())?.firstOrNull { it.isEnabled }
        } catch (e: Exception) { null }
    }

    @JvmStatic
    fun start(context: Context, s: ShortcutInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        return try {
            (context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps)
                .startShortcut(s.`package`, s.id, null, null, Process.myUserHandle())
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
