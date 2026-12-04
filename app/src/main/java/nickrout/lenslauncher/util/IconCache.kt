package nickrout.lenslauncher.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest

/**
 * Finished round icons (and their palette colour), so a reload does not rebuild every icon from every app's
 * resources. Memory first, then disk (files/icons), so even a cold start skips the slow part. An entry is keyed
 * by component and stamped with the app's last update time plus the icon style, so an app update or a style
 * change rebuilds just what changed. The bitmaps in memory are the same objects the grid already holds: no extra RAM.
 */
object IconCache {

    class Entry(@JvmField val bitmap: Bitmap, @JvmField val palette: Int)

    private val memory = HashMap<String, Entry>()   // hash -> entry
    private var disk: HashMap<String, String>? = null // hash -> file name, read once
    private val used = HashSet<String>()

    private fun dir(context: Context) = File(context.filesDir, "icons").apply { mkdirs() }

    private fun hash(component: String, stamp: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest("$component|$stamp".toByteArray())
        return d.joinToString("") { "%02x".format(it) }.substring(0, 24)
    }

    private fun diskIndex(context: Context): HashMap<String, String> {
        disk?.let { return it }
        val map = HashMap<String, String>()
        dir(context).list()?.forEach { name -> map[name.substringBefore('_')] = name }
        disk = map
        return map
    }

    /** Start of a full load: what is not looked up or stored before [endLoad] gets dropped. */
    @JvmStatic
    @Synchronized
    fun beginLoad() = used.clear()

    @JvmStatic
    @Synchronized
    fun get(context: Context, component: String, stamp: String): Entry? {
        val h = hash(component, stamp)
        memory[h]?.let { used.add(h); return it }
        val name = diskIndex(context)[h] ?: return null
        return try {
            val bmp = BitmapFactory.decodeFile(File(dir(context), name).path) ?: return null
            val palette = name.substringAfter('_').substringBefore('.').toLong(16).toInt()
            Entry(bmp, palette).also { memory[h] = it; used.add(h) }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    @JvmStatic
    @Synchronized
    fun put(context: Context, component: String, stamp: String, entry: Entry) {
        val h = hash(component, stamp)
        memory[h] = entry
        used.add(h)
        val name = h + "_" + Integer.toHexString(entry.palette) + ".png"
        try {
            File(dir(context), name).outputStream().use { entry.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            diskIndex(context)[h] = name
        } catch (e: Exception) {
            e.printStackTrace() // disk full etc.: memory still works
        }
    }

    /** End of a full load: forget icons of apps that are gone or changed. */
    @JvmStatic
    @Synchronized
    fun endLoad(context: Context) {
        memory.keys.retainAll(used)
        val index = diskIndex(context)
        val it = index.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in used) {
                File(dir(context), e.value).delete()
                it.remove()
            }
        }
    }

    /** Settings that change every icon (style, icon pack) can just clear everything. */
    @JvmStatic
    @Synchronized
    fun clear(context: Context) {
        memory.clear()
        dir(context).listFiles()?.forEach { it.delete() }
        disk = HashMap()
    }
}
