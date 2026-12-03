package dev.pocketfront

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Fingerprints ROMs the way RetroAchievements does, so a game is matched to its exact
 * achievement set instead of guessing from the name.
 *
 * Covers cartridge systems and arcade. Disc systems (PlayStation, Saturn, Dreamcast…) and the
 * Nintendo DS use more involved methods; those fall back to matching by name.
 */
object RaHash {
    private const val MAX = 64L * 1024 * 1024

    private val arcade = setOf("fbneo", "mame", "cps1", "cps2", "cps3", "neogeo", "naomi", "atomiswave")
    private val plain = setOf(
        "gb", "gbc", "gba", "genesis", "mastersystem", "gamegear", "sega32x", "sg-1000", "atari2600", "atarijaguar",
        "ngp", "ngpc", "wonderswan", "wonderswancolor", "virtualboy", "pokemini", "colecovision", "intellivision",
        "msx", "vectrex", "odyssey2", "videopac", "channelf", "arduboy", "wasm4", "megaduck", "supervision",
        "arcadia", "vc4000", "uzebox", "tic80", "satellaview",
    )
    private val special = setOf("nes", "fds", "snes", "n64", "atarilynx", "atari7800", "tg16", "supergrafx")

    fun supports(platformId: String) = platformId in arcade || platformId in plain || platformId in special

    /** The RetroAchievements hash for [file], or null when this system isn't covered. */
    fun hash(file: File, platformId: String): String? = runCatching {
        if (platformId in arcade) return@runCatching md5(file.nameWithoutExtension.toByteArray())
        if (!supports(platformId)) return@runCatching null
        val data = read(file) ?: return@runCatching null
        md5(normalize(data, platformId))
    }.getOrNull()

    /** The ROM bytes, taken out of a single-file .zip if needed. */
    private fun read(file: File): ByteArray? {
        if (file.extension.equals("zip", true)) {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: return null
                    if (!e.isDirectory) {
                        if (e.size > MAX) return null
                        return zip.readBytes()
                    }
                }
            }
        }
        if (file.length() > MAX) return null
        return file.readBytes()
    }

    private fun normalize(d: ByteArray, platform: String): ByteArray = when (platform) {
        // iNES / FDS headers aren't part of the game.
        "nes" -> if (d.startsWith("NES\u001a")) d.copyOfRange(16, d.size) else d
        "fds" -> if (d.startsWith("FDS\u001a")) d.copyOfRange(16, d.size) else d
        // Copier header: 512 extra bytes.
        "snes" -> if (d.size % 1024 == 512) d.copyOfRange(512, d.size) else d
        "tg16", "supergrafx" -> if (d.size % (128 * 1024) == 512) d.copyOfRange(512, d.size) else d
        "atarilynx" -> if (d.startsWith("LYNX\u0000")) d.copyOfRange(64, d.size) else d
        "atari7800" -> if (d.size > 128 && String(d, 1, 9, Charsets.US_ASCII) == "ATARI7800") d.copyOfRange(128, d.size) else d
        "n64" -> n64BigEndian(d)
        else -> d
    }

    /** N64 dumps come in three byte orders; RetroAchievements hashes the big-endian (.z64) one. */
    private fun n64BigEndian(d: ByteArray): ByteArray {
        if (d.size < 4) return d
        return when (d[0].toInt() and 0xFF) {
            0x80 -> d
            0x37 -> d.copyOf().also { o -> var i = 0; while (i + 1 < o.size) { val t = o[i]; o[i] = o[i + 1]; o[i + 1] = t; i += 2 } }
            0x40 -> d.copyOf().also { o ->
                var i = 0
                while (i + 3 < o.size) {
                    val a = o[i]; val b = o[i + 1]
                    o[i] = o[i + 3]; o[i + 1] = o[i + 2]; o[i + 2] = b; o[i + 3] = a
                    i += 4
                }
            }
            else -> d
        }
    }

    private fun ByteArray.startsWith(s: String): Boolean {
        val b = s.toByteArray(Charsets.ISO_8859_1)
        return size >= b.size && b.indices.all { this[it] == b[it] }
    }

    private fun md5(d: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(d).joinToString("") { "%02x".format(it) }
}
