package dev.pocketfront

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One value added to the launch intent. kind: string, bool, int, long, uri, list, ints. */
data class Extra(val key: String, val kind: String, val value: Any)

/** Puts the game file into an intent extra, as a path or as a content:// uri. */
data class GameExtra(val key: String, val asUri: Boolean)

/** One way of opening games: a standalone emulator, or RetroArch with a core. */
data class Player(
    val name: String,
    val pkg: String?,
    val retroarchBuilds: List<String>,
    val activity: String?,
    val action: String?,
    val categories: List<String>,
    val data: String?,
    val type: String?,
    val gameExtra: GameExtra?,
    val extras: List<Extra>,
    val flags: List<String>,
    val files: Set<String>,
    val core: String?,
) {
    val isRetroArch: Boolean get() = retroarchBuilds.isNotEmpty()
    fun accepts(file: File): Boolean = files.isEmpty() || file.extension.lowercase() in files
}

data class Platform(
    val id: String,
    val name: String,
    val folders: List<String>,
    val extensions: Set<String>,
    val thumbnails: String?,
    val players: List<Player>,
)

data class Game(
    val path: String,
    val fileName: String,
    val title: String,
    val platformId: String,
    val localArt: String?,
)

enum class Action {
    Up, Down, Left, Right, Confirm, Back, Favorite, Options, PrevTab, NextTab, PageUp, PageDown, Menu, Random;

    val isDirection: Boolean get() = this == Up || this == Down || this == Left || this == Right
}

object PlatformsConfig {
    /** Built-in platforms, with a platforms.json in the ROM folder replacing or adding entries. */
    fun load(context: Context, romRoot: File?): List<Platform> {
        val base = parse(context.assets.open("platforms.json").bufferedReader().use { it.readText() })
        val custom = romRoot?.let { File(it, "platforms.json") }
            ?.takeIf { it.isFile }
            ?.let { runCatching { parse(it.readText()) }.getOrNull() }
            ?: emptyList()
        val merged = LinkedHashMap<String, Platform>()
        base.forEach { merged[it.id] = it }
        custom.forEach { merged[it.id] = it }
        return merged.values.sortedBy { it.name.lowercase() }
    }

    private fun parse(text: String): List<Platform> {
        val arr = JSONObject(text).getJSONArray("platforms")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            val players = o.optJSONArray("players")?.let { pa ->
                (0 until pa.length()).map { player(pa.getJSONObject(it)) }
            } ?: emptyList()
            val exts = o.optJSONArray("extensions").strings().map { it.lowercase() }.toMutableSet()
            if (exts.isEmpty()) players.forEach { exts += it.files }
            Platform(
                id = id,
                name = o.optString("name", id),
                folders = o.optJSONArray("folders").strings().ifEmpty { listOf(id) },
                extensions = exts,
                thumbnails = o.optString("thumbnails").ifBlank { null },
                players = players,
            )
        }
    }

    private fun player(o: JSONObject): Player {
        val ge = o.optJSONObject("gameExtra")
        return Player(
            name = o.optString("name", "Emulator"),
            pkg = o.optString("pkg").ifBlank { null },
            retroarchBuilds = o.optJSONArray("retroarch").strings(),
            activity = o.optString("activity").ifBlank { null },
            action = o.optString("action").ifBlank { null },
            categories = o.optJSONArray("categories").strings(),
            data = o.optString("data").ifBlank { null },
            type = o.optString("type").ifBlank { null },
            gameExtra = ge?.let { GameExtra(it.getString("key"), it.optString("as") == "uri") },
            extras = o.optJSONArray("extras")?.let { ea ->
                (0 until ea.length()).map { j ->
                    val e = ea.getJSONObject(j)
                    val kind = e.optString("kind", "string")
                    val value: Any = when (kind) {
                        "bool" -> e.optBoolean("value")
                        "list", "ints" -> e.optJSONArray("value").strings()
                        else -> e.optString("value")
                    }
                    Extra(e.getString("key"), kind, value)
                }
            } ?: emptyList(),
            flags = o.optJSONArray("flags").strings(),
            files = o.optJSONArray("files").strings().map { it.lowercase() }.toSet(),
            core = o.optString("core").ifBlank { null },
        )
    }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { getString(it) }
}
