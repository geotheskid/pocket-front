package dev.pocketfront

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private suspend fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "1skidsFrontend/4 (Android frontend)")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        body
    } finally {
        c.disconnect()
    }
}

/** RetroAchievements web API. Needs your username and your web API key (from your RA settings page). */
object RetroAchievements {
    data class Profile(val user: String, val avatar: String, val points: Int, val richPresence: String)
    data class RecentGame(
        val gameId: Int, val title: String, val console: String, val icon: String,
        val achieved: Int, val possible: Int, val lastPlayed: String,
    )
    data class Achievement(
        val title: String, val description: String, val points: Int,
        val badge: String, val game: String, val date: String,
    )

    private const val BASE = "https://retroachievements.org/API/"
    private const val MEDIA = "https://media.retroachievements.org"

    private fun q(user: String, key: String) = "u=${Uri.encode(user)}&y=${Uri.encode(key)}"

    suspend fun profile(user: String, key: String): Profile {
        val o = JSONObject(httpGet("${BASE}API_GetUserProfile.php?${q(user, key)}"))
        return Profile(
            user = o.optString("User", user),
            avatar = o.optString("UserPic").let { if (it.startsWith("http")) it else "$MEDIA$it" },
            points = o.optInt("TotalPoints"),
            richPresence = o.optString("RichPresenceMsg"),
        )
    }

    suspend fun recentGames(user: String, key: String): List<RecentGame> {
        val a = JSONArray(httpGet("${BASE}API_GetUserRecentlyPlayedGames.php?${q(user, key)}&c=50"))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            RecentGame(
                gameId = o.optInt("GameID"),
                title = o.optString("Title"),
                console = o.optString("ConsoleName"),
                icon = "$MEDIA${o.optString("ImageIcon")}",
                achieved = o.optInt("NumAchieved"),
                possible = o.optInt("NumPossibleAchievements"),
                lastPlayed = o.optString("LastPlayed"),
            )
        }
    }

    suspend fun recentAchievements(user: String, key: String): List<Achievement> {
        // Everything earned in the last 30 days.
        val a = JSONArray(httpGet("${BASE}API_GetUserRecentAchievements.php?${q(user, key)}&m=43200"))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Achievement(
                title = o.optString("Title"),
                description = o.optString("Description"),
                points = o.optInt("Points"),
                badge = "$MEDIA/Badge/${o.optString("BadgeName")}.png",
                game = o.optString("GameTitle"),
                date = o.optString("Date"),
            )
        }
    }
}

/** SteamGridDB: cover art for games and apps that have none. Needs an API key from steamgriddb.com. */
object SteamGridDb {
    private const val BASE = "https://www.steamgriddb.com/api/v2"

    /** The best portrait grid for [name], or null if none was found. */
    suspend fun findGrid(key: String, name: String, portrait: Boolean = true): String? {
        val auth = mapOf("Authorization" to "Bearer $key")
        val search = JSONObject(httpGet("$BASE/search/autocomplete/${Uri.encode(name)}", auth))
        val id = search.optJSONArray("data")?.optJSONObject(0)?.optInt("id") ?: return null
        val dims = if (portrait) "?dimensions=600x900,342x482,660x930" else ""
        val grids = JSONObject(httpGet("$BASE/grids/game/$id$dims", auth))
        return grids.optJSONArray("data")?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
    }
}

private suspend fun httpPostJson(url: String, body: String): Int = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", "1skidsFrontend/4 (Android frontend)")
        c.outputStream.use { it.write(body.toByteArray()) }
        c.responseCode
    } finally {
        c.disconnect()
    }
}

/** Per-game RetroAchievements data, found from a ROM fingerprint. */
object RaGames {
    data class Cheevo(
        val title: String, val description: String, val points: Int,
        val badge: String, val earned: String?, val earnedHardcore: String?,
    )
    data class Progress(
        val gameId: Int, val title: String, val console: String, val boxArt: String,
        val achieved: Int, val possible: Int, val cheevos: List<Cheevo>,
    )

    private const val MEDIA = "https://media.retroachievements.org"

    /** The RetroAchievements game id for a ROM hash (0 when the file isn't known). Needs no account. */
    suspend fun resolveHash(hash: String): Int {
        val o = JSONObject(httpGet("https://retroachievements.org/dorequest.php?r=gameid&m=$hash"))
        return o.optInt("GameID", 0)
    }

    suspend fun progress(user: String, key: String, gameId: Int): Progress {
        val o = JSONObject(
            httpGet(
                "https://retroachievements.org/API/API_GetGameInfoAndUserProgress.php?g=$gameId" +
                    "&u=${Uri.encode(user)}&y=${Uri.encode(key)}"
            )
        )
        val list = o.optJSONObject("Achievements")
        val cheevos = if (list == null) emptyList() else list.keys().asSequence().map { k ->
            val a = list.getJSONObject(k)
            Cheevo(
                title = a.optString("Title"),
                description = a.optString("Description"),
                points = a.optInt("Points"),
                badge = "$MEDIA/Badge/${a.optString("BadgeName")}.png",
                earned = a.optString("DateEarned").takeIf { it.isNotBlank() && it != "null" },
                earnedHardcore = a.optString("DateEarnedHardcore").takeIf { it.isNotBlank() && it != "null" },
            )
        }.sortedWith(compareBy<Cheevo> { it.earned == null }.thenBy { it.title }).toList()
        return Progress(
            gameId = gameId,
            title = o.optString("Title"),
            console = o.optString("ConsoleName"),
            boxArt = o.optString("ImageBoxArt").let { if (it.isBlank()) "" else "$MEDIA$it" },
            achieved = o.optInt("NumAwardedToUser", cheevos.count { it.earned != null }),
            possible = o.optInt("NumAchievements", cheevos.size),
            cheevos = cheevos,
        )
    }
}

/** Steam Web API: needs your Steam Web API key (steamcommunity.com/dev/apikey). */
object Steam {
    data class Player(
        val steamId: String, val name: String, val avatar: String,
        val state: Int, val game: String?,
    ) {
        val stateText: String
            get() = when {
                game != null -> "Playing $game"
                state == 0 -> "Offline"
                state == 2 -> "Busy"
                state == 3 -> "Away"
                state == 4 -> "Snooze"
                else -> "Online"
            }
    }
    data class OwnedGame(val appId: Int, val name: String, val minutes: Int, val lastPlayed: Long)
    data class Cheevo(val name: String, val description: String, val icon: String, val achieved: Boolean, val unlocked: Long)

    private const val API = "https://api.steampowered.com"
    const val CDN = "https://cdn.cloudflare.steamstatic.com/steam/apps"

    /** Turns a SteamID64, profile name or profile link into a SteamID64. */
    suspend fun resolve(key: String, input: String): String? {
        val t = input.trim().trimEnd('/')
        val last = t.substringAfterLast('/')
        if (last.length == 17 && last.all { it.isDigit() }) return last
        val o = JSONObject(httpGet("$API/ISteamUser/ResolveVanityURL/v1/?key=${Uri.encode(key)}&vanityurl=${Uri.encode(last)}"))
            .optJSONObject("response") ?: return null
        return if (o.optInt("success") == 1) o.optString("steamid") else null
    }

    suspend fun players(key: String, ids: List<String>): List<Player> {
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(100).flatMap { chunk ->
            val a = JSONObject(httpGet("$API/ISteamUser/GetPlayerSummaries/v2/?key=${Uri.encode(key)}&steamids=${chunk.joinToString(",")}"))
                .optJSONObject("response")?.optJSONArray("players") ?: return@flatMap emptyList()
            (0 until a.length()).map { i ->
                val p = a.getJSONObject(i)
                Player(
                    steamId = p.optString("steamid"),
                    name = p.optString("personaname"),
                    avatar = p.optString("avatarfull"),
                    state = p.optInt("personastate"),
                    game = p.optString("gameextrainfo").takeIf { it.isNotBlank() },
                )
            }
        }
    }

    suspend fun friends(key: String, id: String): List<String> {
        val a = JSONObject(httpGet("$API/ISteamUser/GetFriendList/v1/?key=${Uri.encode(key)}&steamid=$id&relationship=friend"))
            .optJSONObject("friendslist")?.optJSONArray("friends") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it).optString("steamid") }
    }

    suspend fun owned(key: String, id: String): List<OwnedGame> {
        val a = JSONObject(
            httpGet("$API/IPlayerService/GetOwnedGames/v1/?key=${Uri.encode(key)}&steamid=$id&include_appinfo=1&include_played_free_games=1")
        ).optJSONObject("response")?.optJSONArray("games") ?: return emptyList()
        return (0 until a.length()).map { i ->
            val g = a.getJSONObject(i)
            OwnedGame(g.optInt("appid"), g.optString("name"), g.optInt("playtime_forever"), g.optLong("rtime_last_played") * 1000)
        }
    }

    suspend fun achievements(key: String, id: String, appId: Int): List<Cheevo> {
        val mine = JSONObject(httpGet("$API/ISteamUserStats/GetPlayerAchievements/v1/?key=${Uri.encode(key)}&steamid=$id&appid=$appId"))
            .optJSONObject("playerstats")?.optJSONArray("achievements") ?: return emptyList()
        val schema = runCatching {
            JSONObject(httpGet("$API/ISteamUserStats/GetSchemaForGame/v2/?key=${Uri.encode(key)}&appid=$appId"))
                .optJSONObject("game")?.optJSONObject("availableGameStats")?.optJSONArray("achievements")
        }.getOrNull()
        val info = HashMap<String, org.json.JSONObject>()
        if (schema != null) for (i in 0 until schema.length()) schema.getJSONObject(i).let { info[it.optString("name")] = it }
        return (0 until mine.length()).map { i ->
            val a = mine.getJSONObject(i)
            val s = info[a.optString("apiname")]
            val got = a.optInt("achieved") == 1
            Cheevo(
                name = s?.optString("displayName")?.takeIf { it.isNotBlank() } ?: a.optString("apiname"),
                description = s?.optString("description").orEmpty(),
                icon = s?.optString(if (got) "icon" else "icongray").orEmpty(),
                achieved = got,
                unlocked = a.optLong("unlocktime") * 1000,
            )
        }.sortedWith(compareBy<Cheevo> { !it.achieved }.thenBy { it.name })
    }
}

/** Posts "now playing" to a Discord channel through a webhook you create in that channel's settings. */
object DiscordWebhook {
    fun valid(url: String) =
        url.startsWith("https://discord.com/api/webhooks/") || url.startsWith("https://discordapp.com/api/webhooks/") ||
            url.startsWith("https://ptb.discord.com/api/webhooks/") || url.startsWith("https://canary.discord.com/api/webhooks/")

    suspend fun nowPlaying(url: String, title: String, system: String, emulator: String?, image: String?): Boolean {
        if (!valid(url)) return false
        val embed = JSONObject()
            .put("title", "🎮 $title")
            .put("description", system + (emulator?.let { " · $it" } ?: ""))
            .put("color", 0x5EE6C8)
            .put("footer", JSONObject().put("text", "#1skids frontend"))
        if (image != null && image.startsWith("https://")) embed.put("thumbnail", JSONObject().put("url", image))
        val body = JSONObject()
            .put("username", "#1skids frontend")
            .put("embeds", org.json.JSONArray().put(embed))
            .toString()
        return runCatching { httpPostJson(url, body) in 200..299 }.getOrDefault(false)
    }
}
