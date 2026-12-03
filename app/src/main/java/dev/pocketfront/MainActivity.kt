package dev.pocketfront

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.pocketfront.ui.PocketFrontApp
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private val vm: LibraryViewModel by viewModels()
    private val stick = StickRepeater { emit(it, SOURCE_STICK) }

    private var lastDir: Action? = null
    private var lastDirAt = 0L
    private var lastSource = 0
    private var lastKeyDirAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
        setContent { PocketFrontApp(vm) }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        vm.onResume()
    }

    override fun onPause() {
        super.onPause()
        stick.reset()
        vm.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = Input.map(event, vm.prefs.swapAB) ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) {
                emit(action, SOURCE_KEY)
            } else if (action.isDirection && SystemClock.uptimeMillis() - lastDirAt >= 85) {
                // Held D-pad: keep moving, but at a readable speed.
                emit(action, SOURCE_KEY)
            }
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.action == MotionEvent.ACTION_MOVE) {
            stick.update(event)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun emit(action: Action, source: Int) {
        val now = SystemClock.uptimeMillis()
        if (action.isDirection) {
            // Some controllers report the D-pad as both buttons and an axis.
            // Count each press once.
            if (source == SOURCE_KEY) {
                lastKeyDirAt = now
            } else if (now - lastKeyDirAt < 400) {
                return
            }
            if (action == lastDir && source != lastSource && now - lastDirAt < 150) return
            lastDir = action
            lastDirAt = now
            lastSource = source
        }
        if (!vm.onAction(action) && action == Action.Back) moveTaskToBack(true)
        if (action.isDirection && vm.prefs.haptics) {
            window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    companion object {
        private const val SOURCE_KEY = 1
        private const val SOURCE_STICK = 2
    }
}

object Input {
    fun map(e: KeyEvent, swapAB: Boolean): Action? = when (e.keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> Action.Up
        KeyEvent.KEYCODE_DPAD_DOWN -> Action.Down
        KeyEvent.KEYCODE_DPAD_LEFT -> Action.Left
        KeyEvent.KEYCODE_DPAD_RIGHT -> Action.Right
        KeyEvent.KEYCODE_BUTTON_A -> if (swapAB) Action.Back else Action.Confirm
        KeyEvent.KEYCODE_BUTTON_B -> if (swapAB) Action.Confirm else Action.Back
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> Action.Confirm
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> Action.Back
        KeyEvent.KEYCODE_BUTTON_X -> Action.Favorite
        KeyEvent.KEYCODE_BUTTON_Y -> Action.Options
        KeyEvent.KEYCODE_BUTTON_L1 -> Action.PrevTab
        KeyEvent.KEYCODE_BUTTON_R1 -> Action.NextTab
        KeyEvent.KEYCODE_BUTTON_L2 -> Action.PageUp
        KeyEvent.KEYCODE_BUTTON_R2 -> Action.PageDown
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> Action.Menu
        KeyEvent.KEYCODE_BUTTON_SELECT -> Action.Quick
        KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_SEARCH -> Action.Search
        KeyEvent.KEYCODE_BUTTON_THUMBR -> Action.Zoom
        else -> null
    }
}

/** Turns the left stick (and D-pad axes) into repeating moves. */
class StickRepeater(private val onMove: (Action) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var current: Action? = null
    private val repeater = object : Runnable {
        override fun run() {
            val a = current ?: return
            onMove(a)
            handler.postDelayed(this, 110)
        }
    }

    fun update(e: MotionEvent) {
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val x = if (abs(hx) > 0.5f) hx else e.getAxisValue(MotionEvent.AXIS_X)
        val y = if (abs(hy) > 0.5f) hy else e.getAxisValue(MotionEvent.AXIS_Y)
        val dir = when {
            abs(x) < 0.55f && abs(y) < 0.55f -> null
            abs(x) > abs(y) -> if (x > 0) Action.Right else Action.Left
            else -> if (y > 0) Action.Down else Action.Up
        }
        if (dir != current) {
            handler.removeCallbacks(repeater)
            current = dir
            if (dir != null) {
                onMove(dir)
                handler.postDelayed(repeater, 380)
            }
        }
    }

    fun reset() {
        handler.removeCallbacks(repeater)
        current = null
    }
}
