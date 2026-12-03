package dev.pocketfront

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Checks GitHub for a newer build, downloads it and hands it to Android's installer. */
object Updater {
    /** The GitHub repo the builds are published to. */
    const val REPO = "geotheskid/pocket-front"

    data class Release(
        val build: Int,
        val name: String,
        val notes: String,
        val apiUrl: String,
        val downloadUrl: String,
        val size: Long,
    )

    fun currentBuild(ctx: Context): Int = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
    }.getOrDefault(0)

    private fun open(url: String, token: String, accept: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "1skidsFrontend-updater")
        c.setRequestProperty("Accept", accept)
        if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer ${token.trim()}")
        return c
    }

    /** The newest release, or an error message explaining why it couldn't be read. */
    suspend fun latest(token: String): Result<Release> = withContext(Dispatchers.IO) {
        runCatching {
            val c = open("https://api.github.com/repos/$REPO/releases/latest", token, "application/vnd.github+json")
            try {
                when (c.responseCode) {
                    200 -> {}
                    401, 403 -> throw IllegalStateException("GitHub refused the token. Check it in Settings → System & Advanced → Updates.")
                    404 -> throw IllegalStateException(
                        if (token.isBlank()) "The repo is private. Add a GitHub token in Updates, or make the repo public."
                        else "No release found, or the token can't see the repo."
                    )
                    else -> throw IllegalStateException("GitHub answered ${c.responseCode}")
                }
                val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val tag = o.optString("tag_name")
                val build = tag.substringAfterLast('-').toIntOrNull() ?: tag.filter { it.isDigit() }.toIntOrNull() ?: 0
                val assets = o.optJSONArray("assets")
                val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk") }
                    ?: throw IllegalStateException("The newest release has no APK")
                Release(
                    build = build,
                    name = o.optString("name", tag),
                    notes = o.optString("body"),
                    apiUrl = apk.optString("url"),
                    downloadUrl = apk.optString("browser_download_url"),
                    size = apk.optLong("size"),
                )
            } finally {
                c.disconnect()
            }
        }
    }

    /** Downloads the APK into the app's cache. [progress] gets 0..1. */
    suspend fun download(ctx: Context, release: Release, token: String, progress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val out = File(dir, "1skids-frontend-${release.build}.apk")
            var c = if (token.isBlank()) {
                open(release.downloadUrl, "", "application/octet-stream")
            } else {
                // Private repos: ask the API for the file, then follow its redirect without the token.
                open(release.apiUrl, token, "application/octet-stream").apply { instanceFollowRedirects = false }
            }
            if (c.responseCode in 300..399) {
                val location = c.getHeaderField("Location")
                c.disconnect()
                c = open(location, "", "application/octet-stream")
            }
            try {
                if (c.responseCode !in 200..299) throw IllegalStateException("Download failed (${c.responseCode})")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: release.size
                c.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                c.disconnect()
            }
            out
        }

    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    /** Opens Android's installer for [apk]. Returns an error message, or null. */
    fun install(ctx: Context, apk: File): String? {
        if (!canInstall(ctx)) {
            SystemControls.open(ctx, Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, withPackage = true)
            return "Allow \"Install unknown apps\" for #1skids frontend, then press Install again"
        }
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(intent) }.exceptionOrNull()?.let { "Couldn't open the installer: ${it.message}" }
    }
}
