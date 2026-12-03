package dev.pocketfront

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class Sfx { Move, Select, Back, Launch, Open, Switch, Error }

/**
 * Interface sounds. "Soft" and "Retro" are made on the device (no sound files shipped);
 * "Custom" plays move/select/back/launch/open/switch/error files from ROMs/sounds.
 */
object Sounds {
    private var pool: SoundPool? = null
    private val ids = HashMap<Sfx, Int>()
    private var pack = ""
    private var volume = 0.6f
    private var systemMode = false
    private var am: AudioManager? = null

    fun configure(ctx: Context, newPack: String, vol: Int, roots: List<String>) {
        volume = vol.coerceIn(0, 10) / 10f
        if (newPack == pack) return
        pack = newPack
        pool?.release()
        pool = null
        ids.clear()
        am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        systemMode = newPack == "system"
        if (newPack == "off" || systemMode) return
        val sp = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            ).build()
        pool = sp
        val dir = File(ctx.cacheDir, "sfx-$newPack").apply { mkdirs() }
        Sfx.entries.forEach { s ->
            val file = if (newPack == "custom") customFile(roots, s) else synth(dir, s, retro = newPack == "retro")
            if (file != null) ids[s] = sp.load(file.absolutePath, 1)
        }
    }

    fun play(s: Sfx) {
        if (pack == "off") return
        if (systemMode) {
            val fx = when (s) {
                Sfx.Move -> AudioManager.FX_FOCUS_NAVIGATION_DOWN
                Sfx.Back -> AudioManager.FX_KEYPRESS_RETURN
                Sfx.Error -> AudioManager.FX_KEYPRESS_INVALID
                else -> AudioManager.FX_KEY_CLICK
            }
            am?.playSoundEffect(fx, volume)
            return
        }
        val id = ids[s] ?: return
        pool?.play(id, volume, volume, 1, 0, 1f)
    }

    private fun customFile(roots: List<String>, s: Sfx): File? {
        val name = s.name.lowercase()
        return roots.map { File(it, "sounds") }.flatMap { d ->
            listOf("wav", "ogg", "mp3").map { File(d, "$name.$it") }
        }.firstOrNull { it.isFile }
    }

    // ---------------- tiny synthesizer ----------------

    private const val RATE = 22050

    /** Notes as (frequency Hz, length ms). */
    private fun notes(s: Sfx): List<Pair<Double, Int>> = when (s) {
        Sfx.Move -> listOf(1320.0 to 22)
        Sfx.Select -> listOf(880.0 to 40, 1320.0 to 60)
        Sfx.Back -> listOf(990.0 to 40, 660.0 to 60)
        Sfx.Launch -> listOf(660.0 to 60, 880.0 to 60, 1320.0 to 140)
        Sfx.Open -> listOf(740.0 to 35, 1110.0 to 45)
        Sfx.Switch -> listOf(1040.0 to 30, 1560.0 to 35)
        Sfx.Error -> listOf(220.0 to 90, 180.0 to 120)
    }

    private fun synth(dir: File, s: Sfx, retro: Boolean): File {
        val f = File(dir, "${s.name.lowercase()}.wav")
        if (f.isFile) return f
        val pcm = ByteArrayOutputStream()
        for ((freq, ms) in notes(s)) {
            val n = RATE * ms / 1000
            for (i in 0 until n) {
                val t = i.toDouble() / RATE
                val phase = sin(2 * PI * freq * t)
                val wave = if (retro) (if (phase >= 0) 0.6 else -0.6) else phase
                // Quick attack, smooth decay, so clicks don't pop.
                val env = (if (i < 40) i / 40.0 else 1.0) * exp(-3.0 * i / n)
                val v = (wave * env * 0.5 * Short.MAX_VALUE).toInt().toShort()
                pcm.write(v.toInt() and 0xFF)
                pcm.write((v.toInt() shr 8) and 0xFF)
            }
        }
        val data = pcm.toByteArray()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.size); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.size)
        }.array()
        f.writeBytes(header + data)
        return f
    }
}
