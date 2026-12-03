package dev.pocketfront

import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.io.File

/** Device controls for the quick settings panel, plus permission checks. */
object SystemControls {
    fun wifiConnected(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun online(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    fun battery(ctx: Context): Pair<Int, Boolean> {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) to bm.isCharging
    }

    fun freeSpace(path: String): String = runCatching {
        val s = StatFs(path)
        val free = s.availableBytes / 1_000_000_000.0
        val total = s.totalBytes / 1_000_000_000.0
        "%.0f GB free of %.0f GB".format(free, total)
    }.getOrDefault("")

    // ---- brightness (needs "Modify system settings") ----

    fun canWriteSettings(ctx: Context) = Settings.System.canWrite(ctx)

    fun brightness(ctx: Context): Int =
        runCatching { Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128)

    fun setBrightness(ctx: Context, value: Int): Boolean {
        if (!canWriteSettings(ctx)) return false
        return runCatching {
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(1, 255))
        }.isSuccess
    }

    // ---- volume ----

    fun volume(ctx: Context): Pair<Int, Int> {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) to am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    fun setVolume(ctx: Context, value: Int) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, max), 0)
    }

    // ---- Do Not Disturb (needs "Do Not Disturb access") ----

    fun hasDndAccess(ctx: Context): Boolean =
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted

    fun dndOn(ctx: Context): Boolean =
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).currentInterruptionFilter !=
            NotificationManager.INTERRUPTION_FILTER_ALL

    fun setDnd(ctx: Context, on: Boolean): Boolean {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) return false
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return true
    }

    // ---- usage access: exact play time while the emulator is on screen ----

    fun hasUsageAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Seconds [pkg] spent on screen between [start] and [end] (wall-clock millis). */
    fun foregroundSeconds(ctx: Context, pkg: String, start: Long, end: Long): Long {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        var resumedAt = -1L
        var total = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.packageName != pkg) continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (resumedAt < 0) resumedAt = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> if (resumedAt >= 0) {
                    total += e.timeStamp - resumedAt
                    resumedAt = -1
                }
            }
        }
        if (resumedAt >= 0) total += end - resumedAt
        return total / 1000
    }

    fun hasNotificationAccess(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    /** Opens an Android settings screen. Returns false if the device doesn't have it. */
    fun open(ctx: Context, action: String, withPackage: Boolean = false): Boolean {
        val i = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (withPackage) i.data = Uri.parse("package:${ctx.packageName}")
        return runCatching { ctx.startActivity(i) }.isSuccess ||
            (withPackage && runCatching { ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
    }

    fun storagePathFor(roots: List<String>): String = roots.firstOrNull()?.takeIf { File(it).exists() } ?: "/storage/emulated/0"
}
