package nickrout.lenslauncher.util

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import org.json.JSONObject

/**
 * Finding an app by what it is for ("taxi", "pay", "music") when that is not its name. Android itself says which apps can take a
 * picture, open a map or play music; the rest are fixed words found in package names. And the search learns: what you opened
 * after typing something comes first the next time you type it. All of it stays on the phone.
 */
object AppWords {

    /** [words] = what people type. [does] = something Android can be asked about; [kind] = ApplicationInfo.category; [named] = parts of package names. */
    class Purpose(words: String, internal val does: (() -> Intent)? = null, internal val kind: Int = -1, named: String = "") {
        val words: Set<String> = words.split(' ').toSet()
        val named: List<String> = named.split(' ').filter { it.isNotEmpty() }
    }

    private fun main(category: String) = { Intent(Intent.ACTION_MAIN).addCategory(category) }
    private fun view(uri: String) = { Intent(Intent.ACTION_VIEW, Uri.parse(uri)) }
    private fun send(uri: String) = { Intent(Intent.ACTION_SENDTO, Uri.parse(uri)) }

    internal val PURPOSES = listOf(
        Purpose("camera photo selfie picture", { Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE) }),
        Purpose("browser internet web surf website browse", { Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE) }, named = "browser chrome firefox opera brave duckduckgo"),
        Purpose("email mail inbox", send("mailto:"), named = "mail outlook"),
        Purpose("map maps directions navigate navigation route gps", view("geo:0,0"), named = "maps waze"),
        Purpose("music song songs audio listen podcast", main(Intent.CATEGORY_APP_MUSIC), 1, "music spotify soundcloud deezer podcast"),
        Purpose("sms text texts texting", send("smsto:")),
        Purpose("call phone dial dialer", { Intent(Intent.ACTION_DIAL) }, named = "truecaller"),
        Purpose("contacts people numbers", main(Intent.CATEGORY_APP_CONTACTS), named = "contacts"),
        Purpose("calendar schedule events date", main(Intent.CATEGORY_APP_CALENDAR), named = "calendar"),
        Purpose("calculator math maths calculate", main(Intent.CATEGORY_APP_CALCULATOR), named = "calculator"),
        Purpose("gallery photos pictures images album", main(Intent.CATEGORY_APP_GALLERY), 3, "gallery photos"),
        Purpose("files documents downloads folder storage", { Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.APP_FILES") }, named = "files filemanager fileexplorer documentsui"),
        Purpose("store install download", view("market://details?id=android"), named = "vending aurora fdroid aptoide"),
        Purpose("alarm timer stopwatch clock wake", { Intent("android.intent.action.SHOW_ALARMS") }, named = "clock alarm"),
        Purpose("video videos movie movies film watch series tv cinema stream", kind = 2, named = "youtube netflix primevideo avod hoichoi chorki toffee vlc mxtech disney hulu hotstar bioscope"),
        Purpose("game games gaming play", kind = 0),
        Purpose("social friends feed", kind = 4, named = "facebook instagram twitter threads reddit snapchat tiktok musically linkedin pinterest"),
        Purpose("chat message messages messaging messenger talk", kind = -1, named = "whatsapp orca telegram securesms viber discord wechat tencent.mm imo messaging signal slack kakao"),
        Purpose("news newspaper headlines", kind = 5, named = "news prothomalo bbc cnn"),
        Purpose("bank banking pay payment money cash wallet recharge transfer finance", named = "bank bkash nagad rocket upay paypal wallet cash konasl walletnfcrel revolut wise venmo money"),
        Purpose("taxi cab ride uber car bike", named = "ubercab pathao obhai lyft bolt grab ola taxi careem indrive"),
        Purpose("food eat hungry restaurant order delivery", named = "foodpanda ubereats eats doordash deliveroo zomato swiggy hungrynaki food pizza kfc mcdonald"),
        Purpose("shop shopping buy market groceries", named = "daraz amazon aliexpress ebay shop chaldal rokomari alibaba walmart flipkart shein temu"),
        Purpose("note notes write memo todo", named = "keep notes note notion evernote todo tasks obsidian"),
        Purpose("health fitness workout gym steps exercise run running sleep", named = "fit health strava workout nike samsunghealth gym"),
        Purpose("learn study language course class homework", named = "duolingo classroom coursera edx udemy khan quizlet anki moodle teams"),
        Purpose("weather rain forecast temperature", named = "weather"),
        Purpose("ai assistant bot ask", named = "openai anthropic bard gemini copilot perplexity deepseek assistant grok"),
        Purpose("cloud drive backup", named = "docs drive dropbox onedrive skydrive mega nextcloud"),
        Purpose("translate translation translator", named = "translate translator deepl"),
        Purpose("record recorder voice recording", named = "recorder soundrecorder voicememo"),
        Purpose("scan scanner pdf reader", named = "scan adobe pdf"),
        Purpose("meeting meet conference zoom", named = "zoom meetings teams tachyon webex meet"),
        Purpose("vpn proxy", named = "vpn warp cloudflare tailscale wireguard"),
        Purpose("radio fm", named = "radio fmradio"),
        Purpose("book books read reading ebook", named = "kindle books ebook goodreads readera moonreader"),
    )

    private val SMALL = "a an the my some to of for app apps something i want need open find please get".split(' ').toSet()

    /** What was asked for, or nothing: every word that matters has to belong to it. Words still being typed count from 4 letters. */
    @JvmStatic
    fun purposes(query: String): List<Purpose> {
        val said = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in SMALL }
        if (said.isEmpty() || said.size > 3) return emptyList()
        return PURPOSES.filter { p -> said.all { w -> w in p.words || (w.length >= 4 && p.words.any { it.startsWith(w) }) } }
    }

    private var known: Pair<Any, HashMap<Purpose, Set<String>>>? = null // for one list of apps

    /** Which of [packages] do what [query] asks for. */
    @JvmStatic
    fun packagesFor(c: Context, query: String, packages: Set<String>): Set<String> {
        val asked = purposes(query)
        if (asked.isEmpty()) return emptySet()
        val cache = known?.takeIf { it.first == packages }?.second ?: HashMap<Purpose, Set<String>>().also { known = packages to it }
        return asked.flatMapTo(LinkedHashSet()) { p -> cache.getOrPut(p) { find(c.packageManager, p, packages) } }
    }

    private fun find(pm: PackageManager, p: Purpose, packages: Set<String>): Set<String> {
        val out = LinkedHashSet<String>()
        if (p.does != null) try {
            pm.queryIntentActivities(p.does.invoke(), if (android.os.Build.VERSION.SDK_INT >= 23) PackageManager.MATCH_ALL else 0).mapTo(out) { it.activityInfo.packageName }
        } catch (e: Exception) { e.printStackTrace() }
        for (pkg in packages) {
            val fits = isNamed(pkg, p.named)
            if (!fits && p.kind < 0) continue
            val kind = kindOf(pm, pkg)
            if (kind >= 0 && kind == p.kind || fits && kind != 0) out += pkg // a game about a taxi is a game
        }
        out.retainAll(packages)
        return out
    }

    // a part of the package's name between its dots: the whole of it, or its start or end when that is 4 letters or more. Never the middle:
    // "ola" is in "zeptolab"
    internal fun isNamed(pkg: String, named: List<String>): Boolean {
        val parts = pkg.lowercase().split('.', '_')
        return named.any { f -> if ('.' in f) f in pkg.lowercase() else parts.any { it == f || (f.length >= 4 && (it.startsWith(f) || it.endsWith(f))) } }
    }

    /** ApplicationInfo.category, -1 when the app does not say. */
    @JvmStatic
    fun kindOf(pm: PackageManager, pkg: String): Int = try {
        val a = pm.getApplicationInfo(pkg, 0)
        @Suppress("DEPRECATION")
        if (android.os.Build.VERSION.SDK_INT < 26) -1 else if (a.category < 0 && a.flags and ApplicationInfo.FLAG_IS_GAME != 0) 0 else a.category
    } catch (e: Exception) { -1 }

    // ---- what you opened after typing something

    private const val KEEP = 150
    private const val MISS_MS = 60_000L
    private var missed: Pair<String, Long>? = null // a search that found no app, just closed
    private fun prefs(c: Context) = c.getSharedPreferences("search_picks", Context.MODE_PRIVATE)
    private fun clean(q: String) = q.trim().lowercase().replace(Regex("\\s+"), " ")

    /** The app (its identifier) you opened the last time you typed this, or null. */
    @JvmStatic
    fun pickedFor(c: Context, query: String): String? = prefs(c).getString(clean(query), null)?.let { try { JSONObject(it).getString("id") } catch (e: Exception) { null } }

    @JvmStatic
    fun picked(c: Context, query: String, id: String, now: Long = System.currentTimeMillis()) {
        val q = clean(query)
        if (q.isEmpty() || q.length > 40) return
        missed = null
        val p = prefs(c); val e = p.edit().putString(q, JSONObject().put("id", id).put("at", now).toString())
        if (p.all.size > KEEP) p.all.entries.sortedBy { try { JSONObject(it.value as String).getLong("at") } catch (x: Exception) { 0L } }.take(p.all.size - KEEP).forEach { e.remove(it.key) }
        e.apply()
    }

    /** The list closed on a search without an app: the one opened in the next minute was meant. */
    @JvmStatic
    fun nothingFor(query: String, now: Long = System.currentTimeMillis()) { val q = clean(query); missed = if (q.length in 3..40) q to now else null }

    @JvmStatic
    fun opened(c: Context, id: String, now: Long = System.currentTimeMillis()) {
        val (q, at) = missed ?: return
        missed = null
        if (now - at in 0..MISS_MS) picked(c, q, id, now)
    }

    @JvmStatic
    fun forget(c: Context) { missed = null; prefs(c).edit().clear().apply() }
}
