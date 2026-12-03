package dev.pocketfront

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Everything you can customise in Settings. */
data class Prefs(
    val theme: String = "amoled",      // amoled, dark, light
    val accent: Int = 0,               // index into Accents
    val layout: String = "grid",       // grid, carousel
    val gridSize: Int = 1,             // 0 small, 1 medium, 2 large
    val corners: Int = 1,              // 0 square, 1 rounded, 2 round
    val showTitles: Boolean = false,
    val artFill: Boolean = false,
    val showClock: Boolean = true,
    val clock24: Boolean = false,
    val showBattery: Boolean = true,
    val showHints: Boolean = true,
    val animations: Boolean = true,
    val showRecent: Boolean = true,
    val showFavorites: Boolean = true,
    val sort: String = "name",         // name, recent, playtime
    val onlineArt: Boolean = true,
    val swapAB: Boolean = false,
    val haptics: Boolean = true,
    val showHidden: Boolean = false,
) {
    fun toJson(): String = JSONObject()
        .put("theme", theme).put("accent", accent).put("layout", layout).put("gridSize", gridSize)
        .put("corners", corners).put("showTitles", showTitles).put("artFill", artFill)
        .put("showClock", showClock).put("clock24", clock24).put("showBattery", showBattery)
        .put("showHints", showHints).put("animations", animations).put("showRecent", showRecent)
        .put("showFavorites", showFavorites).put("sort", sort).put("onlineArt", onlineArt)
        .put("swapAB", swapAB).put("haptics", haptics).put("showHidden", showHidden)
        .toString()

    companion object {
        fun fromJson(text: String?): Prefs {
            val d = Prefs()
            val o = runCatching { JSONObject(text ?: return d) }.getOrNull() ?: return d
            return Prefs(
                theme = o.optString("theme", d.theme),
                accent = o.optInt("accent", d.accent),
                layout = o.optString("layout", d.layout),
                gridSize = o.optInt("gridSize", d.gridSize),
                corners = o.optInt("corners", d.corners),
                showTitles = o.optBoolean("showTitles", d.showTitles),
                artFill = o.optBoolean("artFill", d.artFill),
                showClock = o.optBoolean("showClock", d.showClock),
                clock24 = o.optBoolean("clock24", d.clock24),
                showBattery = o.optBoolean("showBattery", d.showBattery),
                showHints = o.optBoolean("showHints", d.showHints),
                animations = o.optBoolean("animations", d.animations),
                showRecent = o.optBoolean("showRecent", d.showRecent),
                showFavorites = o.optBoolean("showFavorites", d.showFavorites),
                sort = o.optString("sort", d.sort),
                onlineArt = o.optBoolean("onlineArt", d.onlineArt),
                swapAB = o.optBoolean("swapAB", d.swapAB),
                haptics = o.optBoolean("haptics", d.haptics),
                showHidden = o.optBoolean("showHidden", d.showHidden),
            )
        }
    }
}

/** Play history for one game. */
data class PlayStats(val seconds: Long = 0, val lastPlayed: Long = 0, val plays: Int = 0)

/** Small saved settings, favorites and play history. */
class Store(context: Context) {
    private val p = context.getSharedPreferences("pocketfront", Context.MODE_PRIVATE)

    var prefs: Prefs
        get() = Prefs.fromJson(p.getString("prefs", null)).let { saved ->
            // Carry over settings from the first version of the app.
            if (p.contains("prefs")) saved
            else saved.copy(onlineArt = p.getBoolean("onlineArt", true), swapAB = p.getBoolean("swapAB", false))
        }
        set(v) = p.edit().putString("prefs", v.toJson()).apply()

    var romRoot: String?
        get() = p.getString("romRoot", null)
        set(v) = p.edit().putString("romRoot", v).apply()

    var setupDone: Boolean
        get() = p.getBoolean("setupDone", p.contains("romRoot"))
        set(v) = p.edit().putBoolean("setupDone", v).apply()

    var lastEntry: String?
        get() = p.getString("lastEntry", null)
        set(v) = p.edit().putString("lastEntry", v).apply()

    fun playerFor(platformId: String): String? = p.getString("player_$platformId", null)
    fun setPlayer(platformId: String, name: String?) =
        p.edit().apply { if (name == null) remove("player_$platformId") else putString("player_$platformId", name) }.apply()

    fun gamePlayers(): Map<String, String> = jsonMap("gamePlayers")
    fun setGamePlayers(map: Map<String, String>) = putJsonMap("gamePlayers", map)

    fun favorites(): Set<String> = p.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
    fun setFavorites(paths: Set<String>) = p.edit().putStringSet("favorites", HashSet(paths)).apply()

    fun hiddenGames(): Set<String> = p.getStringSet("hiddenGames", emptySet())?.toSet() ?: emptySet()
    fun setHiddenGames(paths: Set<String>) = p.edit().putStringSet("hiddenGames", HashSet(paths)).apply()

    fun hiddenPlatforms(): Set<String> = p.getStringSet("hiddenPlatforms", emptySet())?.toSet() ?: emptySet()
    fun setHiddenPlatforms(ids: Set<String>) = p.edit().putStringSet("hiddenPlatforms", HashSet(ids)).apply()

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

    fun stats(): Map<String, PlayStats> = runCatching {
        val o = JSONObject(p.getString("stats", "{}") ?: "{}")
        o.keys().asSequence().associateWith { k ->
            val s = o.getJSONObject(k)
            PlayStats(s.optLong("s"), s.optLong("l"), s.optInt("n"))
        }
    }.getOrDefault(emptyMap())

    fun setStats(stats: Map<String, PlayStats>) {
        val o = JSONObject()
        stats.forEach { (k, v) -> o.put(k, JSONObject().put("s", v.seconds).put("l", v.lastPlayed).put("n", v.plays)) }
        p.edit().putString("stats", o.toString()).apply()
    }

    private fun jsonMap(key: String): Map<String, String> = runCatching {
        val o = JSONObject(p.getString(key, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    private fun putJsonMap(key: String, map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        p.edit().putString(key, o.toString()).apply()
    }
}
