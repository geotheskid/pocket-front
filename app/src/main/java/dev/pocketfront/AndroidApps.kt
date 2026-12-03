package dev.pocketfront

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo

/** Installed Android apps, shown as "Apps" and "Android games" in the library. */
object AndroidApps {
    data class Result(val apps: List<Game>, val games: List<Game>)

    fun load(ctx: Context): Result {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = mutableListOf<Game>()
        val games = mutableListOf<Game>()
        val seen = HashSet<String>()
        runCatching { pm.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList()).forEach { ri ->
            val info = ri.activityInfo?.applicationInfo ?: return@forEach
            val pkg = info.packageName
            if (pkg == ctx.packageName || !seen.add(pkg)) return@forEach
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val installed = runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
            @Suppress("DEPRECATION")
            val isGame = info.category == ApplicationInfo.CATEGORY_GAME || (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            val game = Game(
                path = "app:$pkg",
                fileName = pkg,
                title = label,
                platformId = ANDROID_APPS,
                added = installed,
                meta = GameMeta(desc = if (isGame) "Android game" else "Android app", developer = pkg),
            )
            apps += game
            if (isGame) games += game.copy(platformId = ANDROID_GAMES)
        }
        return Result(apps.sortedBy { it.title.lowercase() }, games.sortedBy { it.title.lowercase() })
    }

    /** Returns an error message, or null if the app opened. */
    fun launch(ctx: Context, pkg: String): String? {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return "That app can't be opened"
        return runCatching {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        }.getOrElse { "Couldn't open the app: ${it.message}" }
    }
}
