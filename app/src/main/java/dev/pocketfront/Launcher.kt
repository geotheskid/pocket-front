package dev.pocketfront

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/** Starts games in emulators. */
object Launcher {
    private val retroArchPackages = listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32")

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun retroArchPackage(ctx: Context): String? = retroArchPackages.firstOrNull { isInstalled(ctx, it) }

    fun isAvailable(ctx: Context, emu: Emulator): Boolean = when (emu.type) {
        "retroarch" -> emu.pkg?.let { isInstalled(ctx, it) } ?: (retroArchPackage(ctx) != null)
        else -> emu.pkg?.let { isInstalled(ctx, it) } ?: false
    }

    /** The emulator picked in settings, or else the first one that's installed. */
    fun pick(ctx: Context, sys: SystemDef, chosenName: String?): Emulator? {
        val chosen = chosenName?.let { n -> sys.emulators.firstOrNull { it.name == n } }
        return chosen
            ?: sys.emulators.firstOrNull { isAvailable(ctx, it) }
            ?: sys.emulators.firstOrNull()
    }

    /** Returns an error message, or null if the game started. */
    fun launch(ctx: Context, game: Game, emu: Emulator): String? {
        val file = File(game.path)
        if (!file.exists()) return "That file is missing. Try rescanning in Settings."
        return try {
            when (emu.type) {
                "retroarch" -> {
                    val intent = retroArch(ctx, file, emu) ?: return "RetroArch isn't installed"
                    ctx.startActivity(intent)
                }
                "extra" -> ctx.startActivity(extra(file, emu))
                else -> launchView(ctx, file, emu)
            }
            null
        } catch (e: ActivityNotFoundException) {
            "${emu.name} isn't installed or can't open this game"
        } catch (e: Exception) {
            "Couldn't start ${emu.name}: ${e.message}"
        }
    }

    private fun retroArch(ctx: Context, file: File, emu: Emulator): Intent? {
        val pkg = emu.pkg ?: retroArchPackage(ctx) ?: return null
        val core = emu.core ?: return null
        val sd = Environment.getExternalStorageDirectory().absolutePath
        val external = "$sd/Android/data/$pkg/files"
        return Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(pkg, "com.retroarch.browser.retroactivity.RetroActivityFuture")
            putExtra("ROM", file.absolutePath)
            putExtra("LIBRETRO", "/data/data/$pkg/cores/${core}_libretro_android.so")
            putExtra("CONFIGFILE", "$external/retroarch.cfg")
            putExtra("IME", Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))
            putExtra("DATADIR", "/data/data/$pkg")
            putExtra("APK", ctx.packageManager.getApplicationInfo(pkg, 0).sourceDir)
            putExtra("SDCARD", sd)
            putExtra("EXTERNAL", external)
            putExtra("QUITFOCUS", "")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
    }

    private fun extra(file: File, emu: Emulator): Intent {
        val pkg = emu.pkg ?: throw ActivityNotFoundException()
        return Intent(emu.action ?: Intent.ACTION_MAIN).apply {
            val activity = emu.activity
            if (activity != null) {
                component = ComponentName(pkg, if (activity.startsWith(".")) pkg + activity else activity)
            } else {
                setPackage(pkg)
            }
            putExtra(emu.extraKey ?: "bootPath", file.absolutePath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
    }

    /** Opens the file the standard Android way, aimed at one emulator app. */
    private fun launchView(ctx: Context, file: File, emu: Emulator) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        fun build(withType: Boolean) = Intent(Intent.ACTION_VIEW).apply {
            if (withType) setDataAndType(uri, "application/octet-stream") else data = uri
            val pkg = emu.pkg
            val activity = emu.activity
            if (pkg != null && activity != null) {
                component = ComponentName(pkg, if (activity.startsWith(".")) pkg + activity else activity)
            } else if (pkg != null) {
                setPackage(pkg)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(build(withType = true))
        } catch (e: ActivityNotFoundException) {
            ctx.startActivity(build(withType = false))
        }
    }
}
