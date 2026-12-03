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
        c.setRequestProperty("User-Agent", "PocketFront/3 (Android frontend)")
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
