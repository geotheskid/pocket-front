package dev.pocketfront

import android.content.Context
import android.os.IBinder
import android.os.Parcel
import android.provider.Settings

/**
 * Retroid / AYN firmware ships a privileged "PServerBinder" service that runs shell commands.
 * Tools like ClusterTune and PULSE use it to work without root. #1skids frontend uses it for the
 * thumbstick lights and to switch on its own permissions in one step.
 *
 * Every command here is a fixed string built only from numbers and this app's package name,
 * never from text typed by the user or read from files.
 */
object PServer {
    private fun binder(): IBinder? = runCatching {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, "PServerBinder") as IBinder?
    }.getOrNull()

    fun available(): Boolean = runCatching { binder()?.isBinderAlive == true }.getOrDefault(false)

    /** Runs a shell command. Returns its output, or null if the service isn't there. */
    fun exec(command: String, wait: Boolean = true): String? {
        val b = binder() ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeStringArray(arrayOf(command, if (wait) "1" else "0"))
            b.transact(0, data, reply, 0)
            runCatching { reply.createByteArray()?.toString(Charsets.UTF_8) }.getOrNull() ?: ""
        } catch (e: Exception) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** Switches on every permission #1skids frontend uses. Returns true if the service ran the commands. */
    fun grantAll(ctx: Context): Boolean {
        val pkg = ctx.packageName
        val listener = "$pkg/$pkg.NotificationService"
        val script = listOf(
            "appops set $pkg MANAGE_EXTERNAL_STORAGE allow",
            "appops set $pkg WRITE_SETTINGS allow",
            "appops set $pkg GET_USAGE_STATS allow",
            "appops set $pkg REQUEST_INSTALL_PACKAGES allow",
            "cmd notification allow_listener $listener",
            "cmd notification allow_dnd $pkg",
        ).joinToString("; ")
        return exec(script) != null
    }
}

/** The RP5's thumbstick lights. */
object StickLights {
    private const val KEY_ENABLED = "joystick_light_enabled"
    private const val KEY_COLOR = "joystick_led_light_picker_color"

    private var lastWrite = ""

    /** True when this device has the stick-light setting at all. */
    fun supported(ctx: Context): Boolean =
        runCatching { Settings.System.getString(ctx.contentResolver, KEY_ENABLED) }.getOrNull() != null

    fun state(ctx: Context): String {
        val on = runCatching { Settings.System.getString(ctx.contentResolver, KEY_ENABLED) }.getOrNull()
        val color = runCatching { Settings.System.getString(ctx.contentResolver, KEY_COLOR) }.getOrNull()
        return "enabled=${on ?: "?"} color=${color ?: "?"}"
    }

    fun setOn(ctx: Context, on: Boolean) = write(ctx, KEY_ENABLED, if (on) "1,1" else "0,0")

    /** Sets both sticks to one color (ARGB). */
    fun setColor(ctx: Context, argb: Int) {
        setOn(ctx, true)
        write(ctx, KEY_COLOR, (argb or 0xFF000000.toInt()).toString())
    }

    private fun write(ctx: Context, key: String, value: String) {
        val tag = "$key=$value"
        if (tag == lastWrite) return
        lastWrite = tag
        // Try the normal settings API first; the firmware may refuse it from a normal app.
        val ok = runCatching { Settings.System.putString(ctx.contentResolver, key, value) }.getOrDefault(false)
        if (!ok) PServer.exec("settings put system $key $value", wait = false)
    }

    /** Everything the device reports about its lights, for troubleshooting. */
    fun diagnostics(): String {
        val settings = PServer.exec("settings list system | grep -iE 'joystick|led|light|rgb'") ?: return "System service not available"
        val leds = PServer.exec("ls /sys/class/leds") ?: ""
        return (settings.trim() + "\nLEDs: " + leds.trim().replace("\n", " ")).trim()
    }

    /** Battery level as a color: green → yellow → red. */
    fun batteryColor(level: Int): Int = when {
        level >= 60 -> 0xFF3DDC84.toInt()
        level >= 30 -> 0xFFFFC400.toInt()
        level >= 15 -> 0xFFFF7A00.toInt()
        else -> 0xFFFF2D2D.toInt()
    }

    /** A stable, bright color for a system id. */
    fun platformColor(id: String): Int {
        val hue = (id.hashCode().toLong() and 0xFFFFFFFF).toFloat() % 360f
        return android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
    }
}
