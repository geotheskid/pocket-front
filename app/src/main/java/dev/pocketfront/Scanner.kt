package dev.pocketfront

import android.os.Environment
import java.io.File

object Scanner {
    private val skipDirs = setOf(
        "media", "images", "videos", "manuals", "downloaded_media", "screenshots",
        "snaps", "covers", "boxart", "box2dfront", "marquees", "saves", "states",
    )
    private val imageExt = setOf("png", "jpg", "jpeg", "webp")

    /** Folders that look like a ROM library, on internal storage and SD cards. */
    fun candidates(): List<File> {
        val bases = mutableListOf(Environment.getExternalStorageDirectory())
        File("/storage").listFiles()
            ?.filter { it.isDirectory && it.name != "emulated" && it.name != "self" }
            ?.forEach { bases += it }
        val seen = HashSet<String>()
        val result = mutableListOf<File>()
        fun add(f: File) {
            if (seen.add(f.absolutePath.lowercase())) result += f
        }
        for (b in bases) {
            b.listFiles()?.forEach { d ->
                if (!d.isDirectory) return@forEach
                val n = d.name.lowercase()
                if (n == "roms" || n == "games") add(d)
                if (n == "emulation") {
                    d.listFiles()?.filter { it.isDirectory && it.name.equals("roms", true) }?.forEach { add(it) }
                }
            }
        }
        return result
    }

    fun scan(root: File, platforms: List<Platform>): Map<String, List<Game>> {
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: return emptyMap()
        val result = LinkedHashMap<String, List<Game>>()
        for (sys in platforms) {
            val matching = dirs.filter { d -> sys.folders.any { it.equals(d.name, ignoreCase = true) } }
            if (matching.isEmpty()) continue
            val games = matching.flatMap { scanSystemDir(it, sys, root) }
                .distinctBy { it.path }
                .sortedBy { it.title.lowercase() }
            if (games.isNotEmpty()) result[sys.id] = games
        }
        return result
    }

    private fun scanSystemDir(dir: File, sys: Platform, root: File): List<Game> {
        val files = mutableListOf<File>()
        collect(dir, 0, files)
        val matches = files.filter { it.extension.lowercase() in sys.extensions }

        // Hide discs that a .m3u playlist already covers, so multi-disc games show once.
        val referenced = HashSet<String>()
        matches.filter { it.extension.equals("m3u", true) }.forEach { m3u ->
            runCatching {
                m3u.readLines().map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .forEach { line -> referenced += File(m3u.parentFile, line).absolutePath }
            }
        }

        val esdeRoots = listOf(
            File(Environment.getExternalStorageDirectory(), "ES-DE/downloaded_media"),
            File(root.parentFile ?: root, "ES-DE/downloaded_media"),
        ).distinctBy { it.absolutePath }
        val artDirs = listOf("media/covers", "media/boxart", "media/box2dfront", "media/images", "boxart", "covers", "images")
            .map { File(dir, it) } +
            esdeRoots.map { File(it, "${dir.name}/covers") } +
            listOf(dir)
        val art = HashMap<String, String>()
        artDirs.forEach { d ->
            d.listFiles()?.forEach { f ->
                if (f.isFile && f.extension.lowercase() in imageExt) {
                    art.putIfAbsent(f.nameWithoutExtension.lowercase(), f.absolutePath)
                }
            }
        }

        return matches.filter { it.absolutePath !in referenced }.map { f ->
            val base = f.nameWithoutExtension
            Game(
                path = f.absolutePath,
                fileName = base,
                title = cleanTitle(base),
                platformId = sys.id,
                localArt = art[base.lowercase()],
            )
        }
    }

    private fun collect(dir: File, depth: Int, out: MutableList<File>) {
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith(".")) return@forEach
            if (f.isDirectory) {
                if (depth < 2 && f.name.lowercase() !in skipDirs) collect(f, depth + 1, out)
            } else {
                out += f
            }
        }
    }

    private val tagRegex = Regex("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]")

    /** "Super Mario World (USA) [!]" -> "Super Mario World" */
    fun cleanTitle(name: String): String =
        name.replace(tagRegex, "").replace('_', ' ').trim().ifEmpty { name }
}
