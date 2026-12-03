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
            "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS",
            "cmd role add-role-holder android.app.role.HOME $pkg",
            "cmd notification allow_listener $listener",
            "cmd notification allow_dnd $pkg",
        ).joinToString("; ")
        return exec(script) != null
    }
}

/**
 * The RP5's thumbstick lights, through the same system settings Android's own light controls use:
 * - joystick_light_enabled: "L,R" with 1/0 per stick
 * - joystick_led_light_picker_color: "#ffRRGGBB,#ffRRGGBB" (left, right)
 * - led_light_brightness_percent: 0..100
 */
object StickLights {
    private const val KEY_ENABLED = "joystick_light_enabled"
    private const val KEY_COLOR = "joystick_led_light_picker_color"
    private const val KEY_BRIGHT = "led_light_brightness_percent"

    private var lastState = ""

    fun hex(argb: Int): String = "#ff%06x".format(argb and 0xFFFFFF)

    private fun read(ctx: Context, key: String): String? =
        runCatching { Settings.System.getString(ctx.contentResolver, key) }.getOrNull()
            ?: PServer.exec("settings get system $key")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    /** Writes one setting. Returns how it was written, or null if every route was blocked. */
    private fun put(ctx: Context, key: String, value: String): String? {
        if (runCatching { Settings.System.putString(ctx.contentResolver, key, value) }.getOrDefault(false)) return "Android settings"
        // Quote the value: a bare # would start a shell comment. Values are only hex, digits and commas.
        if (PServer.exec("settings put system $key '$value'") != null) return "system service"
        return null
    }

    /**
     * Sets the lights. Returns a one-line status for Settings.
     * Skips writing when nothing changed, unless [force] is set.
     */
    fun apply(ctx: Context, on: Boolean, left: Int, right: Int, brightness: Int, force: Boolean = false): String {
        val state = "$on|$left|$right|$brightness"
        if (!force && state == lastState) return "No change"
        lastState = state
        val via = put(ctx, KEY_ENABLED, if (on) "1,1" else "0,0")
            ?: return "Blocked: Android refused the change and the system service isn't available"
        if (on) {
            put(ctx, KEY_COLOR, "${hex(left)},${hex(right)}")
            put(ctx, KEY_BRIGHT, brightness.coerceIn(1, 100).toString())
        }
        val now = read(ctx, KEY_ENABLED)
        return when {
            now == null -> "Sent via $via (couldn't read back)"
            now.startsWith(if (on) "1" else "0") -> (if (on) "On · ${hex(left)} / ${hex(right)} · $brightness%" else "Off") + " · via $via"
            else -> "Sent via $via, but the device still reports $now"
        }
    }

    /** Writes only the color, for smooth effects. */
    fun color(ctx: Context, left: Int, right: Int) {
        put(ctx, KEY_COLOR, "${hex(left)},${hex(right)}")
    }

    fun brightness(ctx: Context, percent: Int) {
        put(ctx, KEY_BRIGHT, percent.coerceIn(1, 100).toString())
    }

    fun reset() {
        lastState = ""
    }

    /** What the device currently reports, for troubleshooting. */
    fun diagnostics(ctx: Context): String {
        val values = listOf(KEY_ENABLED, KEY_COLOR, KEY_BRIGHT).joinToString(" · ") { "${it.substringAfterLast('_')}=${read(ctx, it) ?: "?"}" }
        val service = if (PServer.available()) "system service available" else "system service missing"
        return "$values · $service"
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

    fun hueColor(hue: Float): Int = android.graphics.Color.HSVToColor(floatArrayOf(hue % 360f, 1f, 1f))
}
