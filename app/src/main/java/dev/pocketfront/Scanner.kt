package dev.pocketfront

import android.os.Environment
import java.io.File

/** What a library scan found. */
data class ScanResult(
    val library: Map<String, List<Game>>,
    val gamelistFavorites: Set<String>,
    val gamelistHidden: Set<String>,
)

object Scanner {
    private val skipDirs = setOf(
        "media", "images", "videos", "manuals", "downloaded_media", "screenshots",
        "snaps", "covers", "boxart", "box2dfront", "marquees", "saves", "states", "fanart", "wheel",
    )
    private val imageExt = setOf("png", "jpg", "jpeg", "webp")
    private val videoExt = setOf("mp4", "mkv", "webm", "avi")

    /** Folders that look like a ROM library, on internal storage and SD cards. */
    fun candidates(): List<File> {
        val result = mutableListOf<File>()
        val seen = HashSet<String>()
        fun add(f: File) {
            if (seen.add(f.absolutePath.lowercase())) result += f
        }
        for (b in storageRoots()) {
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

    /** Internal storage plus every SD card / USB drive. */
    fun storageRoots(): List<File> {
        val bases = mutableListOf(Environment.getExternalStorageDirectory())
        File("/storage").listFiles()
            ?.filter { it.isDirectory && it.name != "emulated" && it.name != "self" }
            ?.forEach { bases += it }
        return bases
    }

    /** Images that can be used as wallpapers. */
    fun wallpapers(roots: List<File>): List<String> {
        val dirs = roots.flatMap { listOf(File(it, "wallpapers"), File(it, "media/wallpapers")) } +
            storageRoots().flatMap {
                listOf(File(it, "Pictures/1skids frontend"), File(it, "Pictures/Pocket Front"), File(it, "Pictures/Wallpapers"))
            }
        return dirs.flatMap { d ->
            d.listFiles()?.filter { it.isFile && it.extension.lowercase() in imageExt }?.map { it.absolutePath } ?: emptyList()
        }.distinct().sorted()
    }

    fun scan(roots: List<File>, platforms: List<Platform>, useGamelists: Boolean): ScanResult {
        val result = LinkedHashMap<String, MutableList<Game>>()
        val favs = HashSet<String>()
        val hidden = HashSet<String>()
        for (root in roots) {
            val dirs = root.listFiles()?.filter { it.isDirectory } ?: continue
            val esdeRoots = (storageRoots().map { File(it, "ES-DE") } + File(root.parentFile ?: root, "ES-DE"))
                .distinctBy { it.absolutePath }
                .filter { it.isDirectory }
            for (sys in platforms) {
                val matching = dirs.filter { d -> sys.folders.any { it.equals(d.name, ignoreCase = true) } }
                for (dir in matching) {
                    val games = scanSystemDir(dir, sys, esdeRoots, useGamelists, favs, hidden)
                    if (games.isNotEmpty()) result.getOrPut(sys.id) { mutableListOf() } += games
                }
            }
        }
        val lib = result.mapValues { (_, v) -> v.distinctBy { it.path }.sortedBy { it.title.lowercase() } }
        return ScanResult(lib, favs, hidden)
    }

    private fun scanSystemDir(
        dir: File,
        sys: Platform,
        esdeRoots: List<File>,
        useGamelists: Boolean,
        favs: MutableSet<String>,
        hidden: MutableSet<String>,
    ): List<Game> {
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

        // gamelist.xml: next to the games, or in ES-DE's gamelists folder.
        val gamelist = HashMap<String, GameListEntry>()
        if (useGamelists) {
            listOf("metadata.pegasus.txt", "metadata.txt").forEach { gamelist.putAll(GameLists.readPegasus(File(dir, it), dir)) }
            (listOf(File(dir, "gamelist.xml")) + esdeRoots.map { File(it, "gamelists/${dir.name}/gamelist.xml") })
                .forEach { gamelist.putAll(GameLists.read(it, dir)) }
        }

        // Media folders: ES-DE downloaded_media and a local media folder.
        fun index(dirs: List<File>, exts: Set<String> = imageExt): Map<String, String> {
            val m = HashMap<String, String>()
            dirs.forEach { d ->
                d.listFiles()?.forEach { f ->
                    if (f.isFile && f.extension.lowercase() in exts) m.putIfAbsent(f.nameWithoutExtension.lowercase(), f.absolutePath)
                }
            }
            return m
        }
        fun esde(type: String) = esdeRoots.map { File(it, "downloaded_media/${dir.name}/$type") }
        fun local(vararg names: String) = names.map { File(dir, it) }
        val covers = index(
            local("media/covers", "media/boxart", "media/box2dfront", "media/images", "boxart", "covers", "images") +
                esde("covers") + dir,
        )
        val shots = index(local("media/screenshots", "snaps") + esde("screenshots"))
        val fanart = index(local("media/fanart") + esde("fanart"))
        val marquees = index(local("media/marquees", "media/wheel") + esde("marquees"))
        val titles = index(local("media/titlescreens") + esde("titlescreens"))
        val box3d = index(local("media/3dboxes") + esde("3dboxes"))
        val mix = index(local("media/miximages") + esde("miximages"))
        val videos = index(local("media/videos", "videos") + esde("videos"), videoExt)

        return matches.filter { it.absolutePath !in referenced }.map { f ->
            val base = f.nameWithoutExtension
            val key = base.lowercase()
            val gl = gamelist[f.absolutePath.lowercase()]
            if (gl?.favorite == true) favs += f.absolutePath
            if (gl?.hidden == true) hidden += f.absolutePath
            Game(
                path = f.absolutePath,
                fileName = base,
                title = gl?.name?.takeIf { it.isNotBlank() } ?: cleanTitle(base),
                platformId = sys.id,
                localArt = covers[key] ?: gl?.image ?: gl?.thumbnail,
                meta = GameMeta(
                    desc = gl?.desc.orEmpty(),
                    developer = gl?.developer.orEmpty(),
                    publisher = gl?.publisher.orEmpty(),
                    year = gl?.releaseDate?.take(4)?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } }.orEmpty(),
                    genre = gl?.genre.orEmpty(),
                    players = gl?.players.orEmpty(),
                    rating = gl?.rating ?: 0f,
                    screenshot = shots[key] ?: gl?.thumbnail?.takeIf { gl?.image != null },
                    fanart = fanart[key] ?: gl?.fanart,
                    marquee = marquees[key] ?: gl?.marquee,
                    titlescreen = titles[key] ?: gl?.titleshot,
                    video = videos[key] ?: gl?.video,
                    box3d = box3d[key],
                    mix = mix[key],
                ),
                added = f.lastModified(),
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

    /** Lowercase letters and digits only, for matching titles from different sources. */
    fun normalize(title: String): String =
        cleanTitle(title).lowercase().filter { it.isLetterOrDigit() }
}
