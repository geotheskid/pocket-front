package dev.pocketfront

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import java.io.File

/** Background music from a folder of audio files, paused while a game is running. */
class MusicPlayer(private val onChange: (String?) -> Unit) {
    private var player: MediaPlayer? = null
    private var queue: List<File> = emptyList()
    private var index = 0
    private var volume = 0.5f
    private var enabled = false
    private var paused = false
    private var key = ""

    companion object {
        private val audioExt = setOf("mp3", "ogg", "m4a", "flac", "wav", "opus", "aac")

        fun folders(roots: List<String>): List<File> =
            roots.map { File(it, "music") } +
                Scanner.storageRoots().flatMap { listOf(File(it, "Music/1skids frontend"), File(it, "Music/Pocket Front")) }

        fun findTracks(roots: List<String>): List<File> = folders(roots).flatMap { d ->
            d.listFiles()?.filter { it.isFile && it.extension.lowercase() in audioExt } ?: emptyList()
        }.sortedBy { it.name.lowercase() }
    }

    /** [systemFolder]: a music folder for the selected system, used instead of the main folders when it has tracks. */
    fun configure(on: Boolean, roots: List<String>, vol: Int, shuffle: Boolean, systemFolder: File? = null) {
        volume = (vol.coerceIn(0, 10) / 10f)
        player?.setVolume(volume, volume)
        val systemTracks = systemFolder?.listFiles()?.filter { it.isFile && it.extension.lowercase() in audioExt }.orEmpty()
        val source = if (systemTracks.isNotEmpty()) systemFolder?.absolutePath else "main"
        val newKey = "$on|$roots|$shuffle|$source"
        if (newKey == key) return
        key = newKey
        enabled = on
        stop()
        if (!on) return
        val tracks = systemTracks.ifEmpty { findTracks(roots) }
        queue = if (shuffle) tracks.shuffled() else tracks
        index = 0
        if (!paused) play()
    }

    private fun play() {
        if (!enabled || queue.isEmpty()) {
            onChange(null)
            return
        }
        val file = queue[index % queue.size]
        runCatching {
            player?.release()
            player = MediaPlayer().apply {
                @Suppress("DEPRECATION")
                setAudioStreamType(AudioManager.STREAM_MUSIC)
                setDataSource(file.absolutePath)
                setVolume(volume, volume)
                setOnCompletionListener { next() }
                prepare()
                start()
            }
            onChange(file.nameWithoutExtension)
        }.onFailure { next() }
    }

    fun next() {
        if (queue.isEmpty()) return
        index = (index + 1) % queue.size
        play()
    }

    fun pause() {
        paused = true
        runCatching { if (player?.isPlaying == true) player?.pause() }
    }

    fun resume() {
        paused = false
        if (!enabled) return
        if (player == null) play() else runCatching { player?.start() }
    }

    fun stop() {
        runCatching { player?.release() }
        player = null
        onChange(null)
    }

    @Suppress("unused")
    fun hasTracks(ctx: Context, roots: List<String>) = findTracks(roots).isNotEmpty()
}
