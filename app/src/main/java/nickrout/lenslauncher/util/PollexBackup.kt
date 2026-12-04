package nickrout.lenslauncher.util

import android.content.Context
import android.net.Uri
import android.preference.PreferenceManager
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.ui.PinStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Settings > Launcher > Back up / Restore. One JSON file the user picks with the system file picker:
 * all settings, pinned apps, hidden apps and the usage history. Widgets are not included: their ids only mean
 * something on this phone, so they have to be added again after a restore.
 */
object PollexBackup {

    private const val VERSION = 1
    private const val USAGE_FILE = "usage_launches.json"

    @JvmStatic
    fun export(context: Context, uri: Uri) {
        val json = JSONObject()
        json.put("pollex_backup", VERSION)
        json.put("created", System.currentTimeMillis())

        val prefs = JSONObject()
        @Suppress("DEPRECATION")
        for ((k, v) in PreferenceManager.getDefaultSharedPreferences(context).all) {
            val t = when (v) {
                is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; else -> null
            } ?: continue
            prefs.put(k, JSONObject().put("t", t).put("v", v))
        }
        json.put("settings", prefs)
        json.put("pinned", JSONArray(PinStore.pinned(context).toList()))
        json.put("hidden", JSONArray(AppPersistent.hiddenIdentifiers()))
        val usage = File(context.filesDir, USAGE_FILE)
        if (usage.exists()) json.put("usage", JSONObject(usage.readText()))

        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString(2).toByteArray()) }
    }

    /** Returns false if the file is not a Pollex backup. */
    @JvmStatic
    fun restore(context: Context, uri: Uri): Boolean {
        val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val json = JSONObject(text)
        if (!json.has("pollex_backup")) return false

        @Suppress("DEPRECATION")
        val editor = PreferenceManager.getDefaultSharedPreferences(context).edit()
        val prefs = json.optJSONObject("settings") ?: JSONObject()
        for (k in prefs.keys()) {
            val e = prefs.getJSONObject(k)
            when (e.getString("t")) {
                "b" -> editor.putBoolean(k, e.getBoolean("v"))
                "i" -> editor.putInt(k, e.getInt("v"))
                "l" -> editor.putLong(k, e.getLong("v"))
                "f" -> editor.putFloat(k, e.getDouble("v").toFloat())
                "s" -> editor.putString(k, e.getString("v"))
            }
        }
        editor.commit()

        val pinned = json.optJSONArray("pinned") ?: JSONArray()
        for (key in PinStore.pinned(context)) PinStore.setPinned(context, key, false)
        for (i in 0 until pinned.length()) PinStore.setPinned(context, pinned.getString(i), true)

        for (id in AppPersistent.hiddenIdentifiers()) { // replace, not add: unhide what the backup doesn't hide
            AppPersistent.setAppVisibility(id.substringBefore('-'), id.substringAfter('-'), true)
        }
        val hidden = json.optJSONArray("hidden") ?: JSONArray()
        for (i in 0 until hidden.length()) {
            val id = hidden.getString(i)
            AppPersistent.setAppVisibility(id.substringBefore('-'), id.substringAfter('-'), false)
        }

        json.optJSONObject("usage")?.let { File(context.filesDir, USAGE_FILE).writeText(it.toString()) }
        UsageTracker.load(context)
        ThumbReach.reset(context)
        return true
    }
}
