package dev.pocketfront

import org.json.JSONArray
import org.json.JSONObject
import android.content.Context
import java.io.File

/** How to start one emulator. type is "retroarch", "extra" or "view". */
data class Emulator(
    val name: String,
    val type: String,
    val pkg: String?,
    val activity: String?,
    val action: String?,
    val extraKey: String?,
    val core: String?,
)

data class SystemDef(
    val id: String,
    val name: String,
    val folders: List<String>,
    val extensions: Set<String>,
    val thumbnails: String?,
    val emulators: List<Emulator>,
)

data class Game(
    val path: String,
    val fileName: String,
    val title: String,
    val systemId: String,
    val localArt: String?,
)

enum class Action {
    Up, Down, Left, Right, Confirm, Back, Favorite, PrevTab, NextTab, PageUp, PageDown, Menu, Random;

    val isDirection: Boolean get() = this == Up || this == Down || this == Left || this == Right
}

object SystemsConfig {
    /** Built-in systems, with any systems.json in the ROM folder replacing or adding entries. */
    fun load(context: Context, romRoot: File?): List<SystemDef> {
        val base = parse(context.assets.open("systems.json").bufferedReader().use { it.readText() })
        val custom = romRoot?.let { File(it, "systems.json") }
            ?.takeIf { it.isFile }
            ?.let { runCatching { parse(it.readText()) }.getOrNull() }
            ?: emptyList()
        val merged = LinkedHashMap<String, SystemDef>()
        base.forEach { merged[it.id] = it }
        custom.forEach { merged[it.id] = it }
        return merged.values.toList()
    }

    private fun parse(text: String): List<SystemDef> {
        val arr = JSONObject(text).getJSONArray("systems")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            SystemDef(
                id = id,
                name = o.optString("name", id),
                folders = o.optJSONArray("folders").strings().ifEmpty { listOf(id) },
                extensions = o.optJSONArray("extensions").strings().map { it.lowercase() }.toSet(),
                thumbnails = o.optString("thumbnails").ifBlank { null },
                emulators = o.optJSONArray("emulators")?.let { ea ->
                    (0 until ea.length()).map { j ->
                        val e = ea.getJSONObject(j)
                        Emulator(
                            name = e.optString("name", "Emulator"),
                            type = e.optString("type", "view"),
                            pkg = e.optString("package").ifBlank { null },
                            activity = e.optString("activity").ifBlank { null },
                            action = e.optString("action").ifBlank { null },
                            extraKey = e.optString("extra").ifBlank { null },
                            core = e.optString("core").ifBlank { null },
                        )
                    }
                } ?: emptyList(),
            )
        }
    }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { getString(it) }
}
