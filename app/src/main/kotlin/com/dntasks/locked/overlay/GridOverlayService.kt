package com.dntasks.locked.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.dntasks.agent.perception.GridBadge
import com.dntasks.agent.perception.GridNumberingEngine
import com.dntasks.locked.accessibility.AccessibilityNodeExtractor
import com.dntasks.locked.accessibility.LockedAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Draws numbered accessibility badges (`1, 2, 3...`) over clickable UI elements via
 * `WindowManager` (`TYPE_APPLICATION_OVERLAY`) so motor-impaired users can say
 * "Tap 2" or "Click 4" when apps lack descriptive labels.
 */
class GridOverlayService : Service() {

    private val windowManager by lazy {
        getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }
    private val activeOverlayViews = mutableListOf<View>()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE_GRID -> clearOverlays()
            ACTION_SHOW_GRID -> refreshFromActiveWindow()
        }
        return START_NOT_STICKY
    }

    private fun refreshFromActiveWindow() {
        if (!Settings.canDrawOverlays(this)) return
        val accService = LockedAccessibilityService.activeInstance ?: return
        val snapshot = AccessibilityNodeExtractor().extract(
            rootNode = accService.rootInActiveWindow,
            isDeviceLocked = false,
            windowTitle = accService.latestWindowTitle
        )
        val badges = GridNumberingEngine().buildGrid(snapshot.tree)
        renderBadges(badges)
    }

    fun renderBadges(badges: List<GridBadge>) {
        clearOverlays()
        if (!Settings.canDrawOverlays(this)) return

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        for (badge in badges) {
            val view = TextView(this).apply {
                text = badge.index.toString()
                setTextColor(Color.BLACK)
                textSize = 12f
                setPadding(14, 6, 14, 6)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FFFF6D00"))
                    setStroke(2, Color.WHITE)
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = badge.bounds.left.coerceAtLeast(0)
                y = badge.bounds.top.coerceAtLeast(0)
            }
            windowManager.addView(view, params)
            activeOverlayViews += view
        }
        _visibleBadgeCount.value = activeOverlayViews.size
    }

    private fun clearOverlays() {
        for (view in activeOverlayViews) {
            runCatching { windowManager.removeView(view) }
        }
        activeOverlayViews.clear()
        _visibleBadgeCount.value = 0
    }

    override fun onDestroy() {
        clearOverlays()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SHOW_GRID = "com.dntasks.locked.ACTION_SHOW_GRID"
        const val ACTION_HIDE_GRID = "com.dntasks.locked.ACTION_HIDE_GRID"

        private val _visibleBadgeCount = MutableStateFlow(0)
        val visibleBadgeCount: StateFlow<Int> = _visibleBadgeCount.asStateFlow()
    }
}
