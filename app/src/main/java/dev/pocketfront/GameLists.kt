package dev.pocketfront

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File

/** One <game> entry from an ES-DE / EmulationStation gamelist.xml. */
data class GameListEntry(
    val name: String = "",
    val desc: String = "",
    val developer: String = "",
    val publisher: String = "",
    val releaseDate: String = "",
    val genre: String = "",
    val players: String = "",
    val rating: Float = 0f,
    val image: String? = null,
    val thumbnail: String? = null,
    val marquee: String? = null,
    val video: String? = null,
    val fanart: String? = null,
    val titleshot: String? = null,
    val favorite: Boolean = false,
    val hidden: Boolean = false,
)

object GameLists {
    /** Reads a gamelist.xml. Keys are absolute file paths, lowercased. */
    fun read(file: File, romDir: File): Map<String, GameListEntry> {
        if (!file.isFile) return emptyMap()
        val out = HashMap<String, GameListEntry>()
        runCatching {
            file.inputStream().use { input ->
                val xp = Xml.newPullParser()
                xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                xp.setInput(input, null)
                var fields: HashMap<String, String>? = null
                var tag: String? = null
                while (xp.next() != XmlPullParser.END_DOCUMENT) {
                    when (xp.eventType) {
                        XmlPullParser.START_TAG -> {
                            if (xp.name == "game") fields = HashMap() else if (fields != null) tag = xp.name
                        }
                        XmlPullParser.TEXT -> {
                            val t = tag
                            val f = fields
                            if (t != null && f != null) f[t] = (f[t] ?: "") + xp.text
                        }
                        XmlPullParser.END_TAG -> {
                            if (xp.name == "game") {
                                fields?.let { f -> entry(f, romDir)?.let { (k, v) -> out[k] = v } }
                                fields = null
                            }
                            tag = null
                        }
                    }
                }
            }
        }
        return out
    }

    private fun entry(f: Map<String, String>, romDir: File): Pair<String, GameListEntry>? {
        val rel = f["path"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val abs = resolve(rel, romDir) ?: return null
        fun media(key: String) = f[key]?.trim()?.takeIf { it.isNotEmpty() }?.let { resolve(it, romDir) }
        return abs.lowercase() to GameListEntry(
            name = f["name"]?.trim().orEmpty(),
            desc = f["desc"]?.trim().orEmpty(),
            developer = f["developer"]?.trim().orEmpty(),
            publisher = f["publisher"]?.trim().orEmpty(),
            releaseDate = f["releasedate"]?.trim().orEmpty(),
            genre = f["genre"]?.trim().orEmpty(),
            players = f["players"]?.trim().orEmpty(),
            rating = f["rating"]?.trim()?.toFloatOrNull() ?: 0f,
            image = media("image"),
            thumbnail = media("thumbnail"),
            marquee = media("marquee"),
            video = media("video"),
            fanart = media("fanart"),
            titleshot = media("titleshot"),
            favorite = f["favorite"]?.trim() == "true",
            hidden = f["hidden"]?.trim() == "true",
        )
    }

    private fun resolve(path: String, romDir: File): String? = runCatching {
        val f = when {
            path.startsWith("./") -> File(romDir, path.removePrefix("./"))
            path.startsWith("/") -> File(path)
            path.startsWith("~/") -> null
            else -> File(romDir, path)
        }
        f?.normalize()?.absolutePath
    }.getOrNull()

    /**
     * Reads a Pegasus metadata file (metadata.pegasus.txt / metadata.txt).
     * Keys are absolute file paths, lowercased.
     */
    fun readPegasus(file: File, romDir: File): Map<String, GameListEntry> {
        if (!file.isFile) return emptyMap()
        val out = HashMap<String, GameListEntry>()
        val entries = mutableListOf<MutableMap<String, String>>()
        var current: MutableMap<String, String>? = null
        var lastKey: String? = null
        runCatching {
            file.readLines().forEach { raw ->
                if (raw.isBlank() || raw.trimStart().startsWith("#")) return@forEach
                if (raw.startsWith(" ") || raw.startsWith("\t")) {
                    // Continuation of the previous value.
                    val k = lastKey ?: return@forEach
                    val c = current ?: return@forEach
                    val add = raw.trim()
                    c[k] = if (add == ".") c[k] + "\n" else (c[k].orEmpty() + if (k == "files") "\n$add" else " $add").trim()
                    return@forEach
                }
                val colon = raw.indexOf(':')
                if (colon <= 0) return@forEach
                val key = raw.substring(0, colon).trim().lowercase()
                val value = raw.substring(colon + 1).trim()
                if (key == "game") {
                    current = mutableMapOf("name" to value).also { entries += it }
                } else {
                    current?.put(key, value)
                }
                lastKey = key
            }
        }
        for (e in entries) {
            val files = listOfNotNull(e["file"]) + e["files"].orEmpty().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            fun asset(vararg names: String) = names.firstNotNullOfOrNull { e["assets.$it"] }?.let { File(romDir, it).absolutePath }
            val entry = GameListEntry(
                name = e["name"].orEmpty(),
                desc = e["description"] ?: e["summary"].orEmpty(),
                developer = e["developer"] ?: e["developers"].orEmpty(),
                publisher = e["publisher"] ?: e["publishers"].orEmpty(),
                releaseDate = e["release"].orEmpty().replace("-", ""),
                genre = e["genre"] ?: e["genres"].orEmpty(),
                players = e["players"].orEmpty(),
                rating = e["rating"]?.removeSuffix("%")?.toFloatOrNull()?.let { if (it > 1f) it / 100f else it } ?: 0f,
                image = asset("boxfront", "box_front", "poster"),
                fanart = asset("background", "fanart"),
                marquee = asset("logo", "wheel", "marquee"),
                video = asset("video"),
                titleshot = asset("titlescreen"),
                thumbnail = asset("screenshot", "screenshots"),
            )
            files.forEach { f -> out[File(romDir, f).normalize().absolutePath.lowercase()] = entry }
        }
        return out
    }
}
