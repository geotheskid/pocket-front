package dev.pocketfront

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Small saved settings, favorites and play history. */
class Store(context: Context) {
    private val p = context.getSharedPreferences("pocketfront", Context.MODE_PRIVATE)

    var romRoot: String?
        get() = p.getString("romRoot", null)
        set(v) = p.edit().putString("romRoot", v).apply()

    var onlineArt: Boolean
        get() = p.getBoolean("onlineArt", true)
        set(v) = p.edit().putBoolean("onlineArt", v).apply()

    var swapAB: Boolean
        get() = p.getBoolean("swapAB", false)
        set(v) = p.edit().putBoolean("swapAB", v).apply()

    var lastEntry: String?
        get() = p.getString("lastEntry", null)
        set(v) = p.edit().putString("lastEntry", v).apply()

    fun emulatorFor(systemId: String): String? = p.getString("emu_$systemId", null)
    fun setEmulator(systemId: String, name: String) = p.edit().putString("emu_$systemId", name).apply()

    fun favorites(): Set<String> = p.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
    fun setFavorites(paths: Set<String>) = p.edit().putStringSet("favorites", HashSet(paths)).apply()

    fun recents(): List<String> = runCatching {
        val a = JSONArray(p.getString("recents", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).getString("p") }
    }.getOrDefault(emptyList())

    fun addRecent(path: String) {
        val list = listOf(path) + recents().filter { it != path }
        val a = JSONArray()
        list.take(40).forEach { a.put(JSONObject().put("p", it).put("t", System.currentTimeMillis())) }
        p.edit().putString("recents", a.toString()).apply()
    }
}
