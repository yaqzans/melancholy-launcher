package nickrout.lenslauncher.util

import android.content.SharedPreferences

/**
 * The saved settings with a few pretend values on top, for pictures in Settings of a look that is not chosen yet.
 * Reads see the pretend value first; anything written while this is on is dropped, so a picture never changes a setting.
 */
class TryPrefs(private val real: SharedPreferences, private val tried: Map<String, Any>) : SharedPreferences {
    override fun contains(key: String) = key in tried || real.contains(key)
    override fun getAll(): Map<String, *> = real.all + tried
    override fun getInt(key: String, def: Int) = tried[key] as? Int ?: real.getInt(key, def)
    override fun getLong(key: String, def: Long) = tried[key] as? Long ?: real.getLong(key, def)
    override fun getFloat(key: String, def: Float) = tried[key] as? Float ?: real.getFloat(key, def)
    override fun getBoolean(key: String, def: Boolean) = tried[key] as? Boolean ?: real.getBoolean(key, def)
    override fun getString(key: String, def: String?) = tried[key] as? String ?: real.getString(key, def)
    override fun getStringSet(key: String, def: Set<String>?): Set<String>? = real.getStringSet(key, def)
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        override fun putString(k: String, v: String?) = this
        override fun putStringSet(k: String, v: Set<String>?) = this
        override fun putInt(k: String, v: Int) = this
        override fun putLong(k: String, v: Long) = this
        override fun putFloat(k: String, v: Float) = this
        override fun putBoolean(k: String, v: Boolean) = this
        override fun remove(k: String) = this
        override fun clear() = this
        override fun commit() = true
        override fun apply() = Unit
    }
}
