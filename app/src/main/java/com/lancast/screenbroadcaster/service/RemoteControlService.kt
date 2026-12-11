package com.lancast.screenbroadcaster.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AccessibilityService that executes remote tap, swipe, text-entry, and navigation commands
 * received from the LAN Screen Cast webpage.
 */
class RemoteControlService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) {
            instance = null
        }
        _connected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _connected.value = false
        super.onDestroy()
    }

    fun performTap(nx: Float, ny: Float): Boolean {
        val (w, h) = getDisplaySize()
        val x = (nx.coerceIn(0f, 1f) * (w - 1)).coerceIn(0f, (w - 1).toFloat())
        val y = (ny.coerceIn(0f, 1f) * (h - 1)).coerceIn(0f, (h - 1).toFloat())
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun performSwipe(nx1: Float, ny1: Float, nx2: Float, ny2: Float, durationMs: Long = 220L): Boolean {
        val (w, h) = getDisplaySize()
        val x1 = (nx1.coerceIn(0f, 1f) * (w - 1)).coerceIn(0f, (w - 1).toFloat())
        val y1 = (ny1.coerceIn(0f, 1f) * (h - 1)).coerceIn(0f, (h - 1).toFloat())
        val x2 = (nx2.coerceIn(0f, 1f) * (w - 1)).coerceIn(0f, (w - 1).toFloat())
        val y2 = (ny2.coerceIn(0f, 1f) * (h - 1)).coerceIn(0f, (h - 1).toFloat())
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val clampedDuration = durationMs.coerceIn(50L, 1500L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, clampedDuration)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun performNavAction(action: String): Boolean {
        return when (action.lowercase()) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            "lock" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            } else {
                false
            }
            "vol_up" -> {
                adjustMediaVolume(AudioManager.ADJUST_RAISE)
                true
            }
            "vol_down" -> {
                adjustMediaVolume(AudioManager.ADJUST_LOWER)
                true
            }
            else -> false
        }
    }

    fun inputText(text: String, replace: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return try {
            val existing = if (
                !replace &&
                target.text != null &&
                target.isEditable &&
                !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && target.isShowingHintText)
            ) {
                target.text.toString()
            } else {
                ""
            }
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    existing + text
                )
            }
            target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } finally {
            target.recycle()
        }
    }

    private fun adjustMediaVolume(direction: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
    }

    @Suppress("DEPRECATION")
    private fun getDisplaySize(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(2) to bounds.height().coerceAtLeast(2)
        } else {
            val metrics = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels.coerceAtLeast(2) to metrics.heightPixels.coerceAtLeast(2)
        }
    }

    companion object {
        @Volatile
        var instance: RemoteControlService? = null
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()
    }
}
