package com.dntasks.locked.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live Android [AccessibilityService] for D_N_TASKS (Locked).
 * Observes window changes locally and provides root window access + gesture dispatch.
 */
class LockedAccessibilityService : AccessibilityService() {

    @Volatile
    var latestWindowTitle: String? = null
        private set

    @Volatile
    var latestPackageName: String? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        event.packageName?.toString()?.let { latestPackageName = it }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val title = event.text.firstOrNull()?.toString()
            if (!title.isNullOrBlank()) {
                latestWindowTitle = title
            }
        }
    }

    override fun onInterrupt() {
        // No persistent audio resources held here; orchestrator handles voice feedback.
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
            _isConnected.value = false
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        var activeInstance: LockedAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
