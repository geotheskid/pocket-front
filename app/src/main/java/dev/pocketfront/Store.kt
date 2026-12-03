package dev.pocketfront

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

val PFJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
}

/** Everything you can customise in Settings. */
@Serializable
data class Prefs(
    // ---- Look & Feel ----
    val theme: String = "amoled",          // amoled, dark, light, midnight
    val accent: Int = 0,                   // index into Accents
    val accentFromArt: Boolean = false,    // take the accent color from the selected game's art
    val cursor: String = "outline",        // outline, glow, underline, scale
    val highlight: Int = 2,                // outline thickness 1..5
    val iconStyle: String = "box",         // box, rounded, circle
    val corners: Int = 1,                  // 0 square, 1 rounded, 2 round
    val surface: String = "glass",         // solid, glass
    val wallpaper: String = "game",        // game, custom, gradient, solid
    val wallpaperFile: String? = null,
    val wallpaperBlur: Int = 2,            // 0..4
    val wallpaperDim: Int = 2,             // 0..4
    val heroCard: Boolean = true,
    val heroArt: String = "screenshot",    // screenshot, fanart, title, cover
    val videos: Boolean = true,
    val videoSound: Boolean = false,
    val animations: String = "subtle",     // off, subtle, bouncy
    val fontScale: Int = 1,                // 0 small, 1 normal, 2 large
    val uiScale: Int = 1,                  // 0 compact, 1 normal, 2 big (the screen is laid out at a fixed width)
    val sounds: Boolean = true,
    val music: Boolean = false,
    val musicVolume: Int = 5,              // 0..10
    val musicShuffle: Boolean = true,
    val perSystemMusic: Boolean = true,    // play ROMs/music/<system> while that system is selected
    val soundPack: String = "soft",        // soft, retro, system, custom, off
    val soundVolume: Int = 6,              // 0..10
    val transition: String = "slide",      // slide, fade, zoom, none
    val animSpeed: Int = 1,                // 0 fast, 1 normal, 2 relaxed
    val idleAnimation: Boolean = true,     // the cursor gently breathes

    // ---- Grid & Layout ----
    val layout: String = "row",            // row, grid, carousel, coverflow, list
    val columns: Int = 0,                  // 0 = automatic, else 3..10
    val gridSize: Int = 1,                 // 0 small, 1 medium, 2 large (automatic columns)
    val tileShape: String = "portrait",    // portrait, square, landscape
    val labels: String = "off",            // off, selected, all
    val pageMode: Boolean = false,
    val nav: String = "tabs",              // rail, tabs, hidden
    val artFill: Boolean = false,
    val showClock: Boolean = true,
    val clock24: Boolean = false,
    val showBattery: Boolean = true,
    val showWifi: Boolean = true,
    val showHints: Boolean = true,

    // ---- Library & Data ----
    val roots: List<String> = emptyList(),
    val sort: String = "name",             // name, recent, playtime, added, year, rating, platform
    val showRecent: Boolean = true,
    val showFavorites: Boolean = true,
    val showCollections: Boolean = true,
    val showAllGames: Boolean = false,
    val showUnplayed: Boolean = false,
    val showTopRated: Boolean = false,
    val showAndroidGames: Boolean = true,
    val showApps: Boolean = true,
    val showHidden: Boolean = false,
    val onlineArt: Boolean = true,
    val artType: String = "boxart",        // boxart, title, snap
    val useGamelists: Boolean = true,
    val scanOnStart: Boolean = true,

    // ---- Controls ----
    val swapAB: Boolean = false,
    val haptics: Boolean = true,
    val letterJump: Boolean = true,        // L2/R2 jump by first letter when sorted by name
    val filter: String = "all",            // all, favorites, unplayed, played, completed, notcompleted

    // ---- Integrations ----
    val raUser: String = "",
    val raKey: String = "",
    val sgdbKey: String = "",
    val raIdentify: Boolean = true,        // fingerprint ROMs to find their exact RetroAchievements game
    val steamKey: String = "",
    val steamUser: String = "",            // what you typed: SteamID64, profile name or profile link
    val steamId: String = "",              // the SteamID64 it resolved to
    val showSteam: Boolean = true,         // a "Steam" list with your Steam library
    val discordWebhook: String = "",
    val discordShare: Boolean = false,     // post "now playing" to your Discord channel

    // ---- Updates ----
    val autoUpdateCheck: Boolean = true,
    val updateToken: String = "",          // only needed while the GitHub repo is private

    // ---- System & Advanced ----
    val tracking: String = "simple",       // simple, accurate (needs usage access)
    val lowPower: Boolean = false,
    val startOn: String = "last",          // last, recent, first
    val launchScreen: Boolean = true,      // a short "starting game" screen before the emulator opens
    val screensaver: String = "slideshow", // off, dim, black, slideshow
    val screensaverMinutes: Int = 5,
    val kiosk: Boolean = false,            // lock settings behind a PIN
    val kioskPin: String = "",

    // ---- Retroid Pocket hardware ----
    val ledMode: String = "system",        // system (leave alone), off, accent, game, platform, battery, custom
    val ledColor: Int = 0xFF5EE6C8.toInt(),
    val ledColorRight: Int = 0,            // 0 = same as the left stick
    val ledBrightness: Int = 80,           // percent
    val ledFlashOnLaunch: Boolean = true,
) {
    /** Copies the look and layout from [other], keeping library, account and system settings. */
    fun withLookOf(other: Prefs): Prefs = other.copy(
        roots = roots, sort = sort, showRecent = showRecent, showFavorites = showFavorites,
        showCollections = showCollections, showAllGames = showAllGames, showUnplayed = showUnplayed,
        showTopRated = showTopRated, showAndroidGames = showAndroidGames, showApps = showApps,
        showHidden = showHidden, onlineArt = onlineArt, artType = artType, useGamelists = useGamelists,
        scanOnStart = scanOnStart, swapAB = swapAB, haptics = haptics, letterJump = letterJump,
        raUser = raUser, raKey = raKey, sgdbKey = sgdbKey, raIdentify = raIdentify,
        steamKey = steamKey, steamUser = steamUser, steamId = steamId, showSteam = showSteam,
        discordWebhook = discordWebhook, discordShare = discordShare,
        autoUpdateCheck = autoUpdateCheck, updateToken = updateToken, tracking = tracking, lowPower = lowPower,
        startOn = startOn, music = music, musicVolume = musicVolume, musicShuffle = musicShuffle,
        wallpaperFile = wallpaperFile, filter = filter, kiosk = kiosk, kioskPin = kioskPin,
        screensaver = screensaver, screensaverMinutes = screensaverMinutes, launchScreen = launchScreen,
        ledMode = ledMode, ledColor = ledColor, ledColorRight = ledColorRight, ledBrightness = ledBrightness, ledFlashOnLaunch = ledFlashOnLaunch, perSystemMusic = perSystemMusic,
    )
}

/** Play history for one game. */
@Serializable
data class PlayStats(val seconds: Long = 0, val lastPlayed: Long = 0, val plays: Int = 0)

/** Saved settings, favorites, play history and the library cache. */
class Store(private val context: Context) {
    private val p = context.getSharedPreferences("pocketfront", Context.MODE_PRIVATE)

    var prefs: Prefs
        get() {
            val saved = p.getString("prefs2", null)?.let { runCatching { PFJson.decodeFromString(Prefs.serializer(), it) }.getOrNull() }
            if (saved != null) return saved
            // First run of this version: carry over what the earlier versions saved.
            val old = p.getString("prefs", null)?.let { runCatching { PFJson.decodeFromString(Prefs.serializer(), it) }.getOrNull() } ?: Prefs()
            val root = p.getString("romRoot", null)
            return old.copy(
                roots = listOfNotNull(root),
                swapAB = old.swapAB || p.getBoolean("swapAB", false),
            )
        }
        set(v) = p.edit().putString("prefs2", PFJson.encodeToString(Prefs.serializer(), v)).apply()

    var setupDone: Boolean
        get() = p.getBoolean("setupDone", p.contains("romRoot"))
        set(v) = p.edit().putBoolean("setupDone", v).apply()

    var lastEntry: String?
        get() = p.getString("lastEntry", null)
        set(v) = p.edit().putString("lastEntry", v).apply()

    fun playerChoices(): Map<String, String> =
        p.all.filterKeys { it.startsWith("player_") }.mapNotNull { (k, v) -> (v as? String)?.let { k.removePrefix("player_") to it } }.toMap()

    fun setPlayer(platformId: String, name: String?) =
        p.edit().apply { if (name == null) remove("player_$platformId") else putString("player_$platformId", name) }.apply()

    fun gamePlayers(): Map<String, String> = stringMap("gamePlayers")
    fun setGamePlayers(map: Map<String, String>) = putStringMap("gamePlayers", map)

    fun sgdbArt(): Map<String, String> = stringMap("sgdbArt")
    fun setSgdbArt(map: Map<String, String>) = putStringMap("sgdbArt", map)

    /** ROM path → RetroAchievements game id (0 = no achievements for that file). */
    fun raIds(): Map<String, Int> = stringMap("raIds").mapValues { it.value.toIntOrNull() ?: 0 }
    fun setRaIds(map: Map<String, Int>) = putStringMap("raIds", map.mapValues { it.value.toString() })

    fun raBoxArt(): Map<String, String> = stringMap("raBox")
    fun setRaBoxArt(map: Map<String, String>) = putStringMap("raBox", map)

    fun completed(): Set<String> = p.getStringSet("completed", emptySet())?.toSet() ?: emptySet()
    fun setCompleted(paths: Set<String>) = p.edit().putStringSet("completed", HashSet(paths)).apply()

    fun broken(): Set<String> = p.getStringSet("broken", emptySet())?.toSet() ?: emptySet()
    fun setBroken(paths: Set<String>) = p.edit().putStringSet("broken", HashSet(paths)).apply()

    fun titleOverrides(): Map<String, String> = stringMap("titles")
    fun setTitleOverrides(map: Map<String, String>) = putStringMap("titles", map)

    var permissionsDone: Boolean
        get() = p.getBoolean("permissionsDone", false)
        set(v) = p.edit().putBoolean("permissionsDone", v).apply()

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

    fun collections(): List<GameCollection> = decode("collections", ListSerializer(GameCollection.serializer())) ?: emptyList()
    fun setCollections(list: List<GameCollection>) = encode("collections", ListSerializer(GameCollection.serializer()), list)

    fun presets(): List<Preset> = decode("presets", ListSerializer(Preset.serializer())) ?: emptyList()
    fun setPresets(list: List<Preset>) = encode("presets", ListSerializer(Preset.serializer()), list)

    // ---- library cache: lets the app show your games instantly while it rescans ----

    private val cacheFile get() = File(context.filesDir, "library.json")
    private val cacheSerializer = MapSerializer(String.serializer(), ListSerializer(Game.serializer()))

    fun loadLibraryCache(): Map<String, List<Game>> = runCatching {
        PFJson.decodeFromString(cacheSerializer, cacheFile.readText())
    }.getOrDefault(emptyMap())

    fun saveLibraryCache(lib: Map<String, List<Game>>) {
        runCatching { cacheFile.writeText(PFJson.encodeToString(cacheSerializer, lib)) }
    }

    // ---- backup & restore: every saved value, as JSON ----

    fun exportAll(): String {
        val o = JSONObject()
        p.all.forEach { (k, v) ->
            val e = JSONObject()
            when (v) {
                is String -> e.put("t", "s").put("v", v)
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is Set<*> -> e.put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> return@forEach
            }
            o.put(k, e)
        }
        return JSONObject().put("app", "#1skids frontend").put("version", 3).put("data", o).toString(1)
    }

    fun importAll(text: String) {
        val data = JSONObject(text).getJSONObject("data")
        val ed = p.edit().clear()
        data.keys().forEach { k ->
            val e = data.getJSONObject(k)
            when (e.getString("t")) {
                "s" -> ed.putString(k, e.getString("v"))
                "b" -> ed.putBoolean(k, e.getBoolean("v"))
                "i" -> ed.putInt(k, e.getInt("v"))
                "l" -> ed.putLong(k, e.getLong("v"))
                "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                "set" -> {
                    val a = e.getJSONArray("v")
                    ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet())
                }
            }
        }
        ed.commit()
    }

    fun resetAll() {
        p.edit().clear().commit()
        cacheFile.delete()
    }

    // ---- helpers ----

    private fun stringMap(key: String): Map<String, String> = runCatching {
        val o = JSONObject(p.getString(key, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    private fun putStringMap(key: String, map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        p.edit().putString(key, o.toString()).apply()
    }

    private fun <T> decode(key: String, s: kotlinx.serialization.KSerializer<T>): T? =
        p.getString(key, null)?.let { runCatching { PFJson.decodeFromString(s, it) }.getOrNull() }

    private fun <T> encode(key: String, s: kotlinx.serialization.KSerializer<T>, value: T) =
        p.edit().putString(key, PFJson.encodeToString(s, value)).apply()
}
