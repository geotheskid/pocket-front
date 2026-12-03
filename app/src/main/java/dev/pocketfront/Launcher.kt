package dev.pocketfront

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/** Starts games in emulators, following each player's launch recipe. */
object Launcher {
    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** The package that will actually run this player, or null if none is installed. */
    fun installedApp(ctx: Context, player: Player): String? =
        if (player.isRetroArch) player.retroarchBuilds.firstOrNull { isInstalled(ctx, it) }
        else player.pkg?.takeIf { isInstalled(ctx, it) }

    fun isAvailable(ctx: Context, player: Player): Boolean = installedApp(ctx, player) != null

    /**
     * Picks the player for a game: the game's own choice, then the platform's choice,
     * then the first installed player that accepts the file.
     */
    fun pick(ctx: Context, platform: Platform, game: Game?, gameChoice: String?, platformChoice: String?): Player? {
        val file = game?.let { File(it.path) }
        fun ok(p: Player) = file == null || p.accepts(file)
        listOfNotNull(gameChoice, platformChoice).forEach { name ->
            platform.players.firstOrNull { it.name == name && ok(it) }?.let { return it }
        }
        return platform.players.firstOrNull { ok(it) && isAvailable(ctx, it) }
    }

    /** What happened when a game was started, for the launch log. */
    data class Result(val error: String?, val app: String?, val details: String)

    fun launch(ctx: Context, game: Game, player: Player): Result {
        val file = File(game.path)
        if (!file.exists()) return Result("That file is missing. Try rescanning in Settings.", null, game.path)
        val app = installedApp(ctx, player) ?: return Result("${player.name} isn't installed", null, player.name)
        var details = ""
        return try {
            val intent = buildIntent(ctx, file, player, app)
            details = describe(intent)
            ctx.startActivity(intent)
            Result(null, app, details)
        } catch (e: ActivityNotFoundException) {
            Result("${player.name} couldn't open this game", app, details)
        } catch (e: SecurityException) {
            Result("${player.name} refused the launch: ${e.message}", app, details)
        } catch (e: Exception) {
            Result("Couldn't start ${player.name}: ${e.message}", app, details)
        }
    }

    /** A readable summary of an intent, like an "am start" command. */
    private fun describe(i: Intent): String = buildString {
        i.component?.let { append("-n ${it.flattenToShortString()} ") }
        i.`package`?.let { append("-p $it ") }
        i.action?.let { append("-a $it ") }
        i.categories?.forEach { append("-c $it ") }
        i.data?.let { append("-d $it ") }
        i.type?.let { append("-t $it ") }
        i.extras?.let { b -> b.keySet().forEach { k -> append("-e $k ${b.get(k)} ") } }
    }.trim()

    private fun buildIntent(ctx: Context, file: File, player: Player, app: String): Intent {
        var uri: Uri? = null
        fun fileUri(): Uri = uri ?: FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file).also { uri = it }

        fun fill(template: String): String {
            var s = template
                .replace("{app}", app)
                .replace("{file.path}", file.absolutePath)
                .replace("{file.name}", file.nameWithoutExtension)
            if (s.contains("{file.uri}")) s = s.replace("{file.uri}", fileUri().toString())
            if (s.contains("{file.mime}")) s = s.replace("{file.mime}", mime(file))
            if (s.contains("{ime}")) {
                s = s.replace("{ime}", Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: "")
            }
            if (s.contains("{apk}")) {
                s = s.replace("{apk}", runCatching { ctx.packageManager.getApplicationInfo(app, 0).sourceDir }.getOrDefault(""))
            }
            return s
        }

        val intent = Intent()
        val activity = player.activity
        if (activity != null) {
            intent.component = ComponentName(app, if (activity.startsWith(".")) app + activity else activity)
        } else {
            intent.setPackage(app)
        }
        player.action?.let { intent.action = it }
        player.categories.forEach { intent.addCategory(it) }

        val data = player.data?.let { Uri.parse(fill(it)) }
        val type = player.type?.let { fill(it) }
        when {
            data != null && type != null -> intent.setDataAndType(data, type)
            data != null -> intent.data = data
            type != null -> intent.type = type
        }

        player.gameExtra?.let { ge ->
            intent.putExtra(ge.key, if (ge.asUri) fileUri().toString() else file.absolutePath)
        }

        for (e in player.extras) {
            when (e.kind) {
                "bool" -> intent.putExtra(e.key, e.value as Boolean)
                "int" -> intent.putExtra(e.key, fill(e.value.toString()).toIntOrNull() ?: 0)
                "long" -> intent.putExtra(e.key, fill(e.value.toString()).toLongOrNull() ?: 0L)
                "uri" -> intent.putExtra(e.key, Uri.parse(fill(e.value.toString())))
                "list" -> intent.putExtra(e.key, (e.value as List<*>).map { fill(it.toString()) }.toTypedArray())
                "ints" -> intent.putExtra(e.key, (e.value as List<*>).mapNotNull { it.toString().toIntOrNull() }.toIntArray())
                else -> intent.putExtra(e.key, fill(e.value.toString()))
            }
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if ("clear-task" in player.flags) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if ("clear-top" in player.flags) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)

        // If a content uri was handed out (even inside an extra), let the emulator read and write it.
        uri?.let { u ->
            intent.clipData = ClipData.newRawUri(file.name, u)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            ctx.grantUriPermission(app, u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        return intent
    }

    private fun mime(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
}
