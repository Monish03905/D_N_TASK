package com.dntasks.locked.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

data class AccessibilityEventSignal(
    val eventType: Int,
    val packageName: String,
    val windowTitle: String?,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Event-driven Android [AccessibilityService] for D_N_TASKS (Locked).
 * Listens to `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOW_CONTENT_CHANGED`, exposes
 * reactive UI-change signals for slow-loading screens, and supports node traversal + gestures.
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
        val pkg = event.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            latestPackageName = pkg
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val title = event.text.firstOrNull()?.toString()
            if (!title.isNullOrBlank()) {
                latestWindowTitle = title
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            _uiEvents.tryEmit(
                AccessibilityEventSignal(
                    eventType = event.eventType,
                    packageName = pkg ?: latestPackageName.orEmpty(),
                    windowTitle = latestWindowTitle
                )
            )
        }
    }

    override fun onInterrupt() {
        // Audio resources are managed by LockedAgentOrchestratorService.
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

        private val _uiEvents = MutableSharedFlow<AccessibilityEventSignal>(
            replay = 0,
            extraBufferCapacity = 32,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        val uiEvents: SharedFlow<AccessibilityEventSignal> = _uiEvents.asSharedFlow()

        suspend fun awaitWindowOrContentUpdate(
            expectedPackage: String? = null,
            timeoutMs: Long = 1_500L
        ): Boolean {
            return withTimeoutOrNull(timeoutMs) {
                uiEvents.first { signal ->
                    expectedPackage == null || signal.packageName == expectedPackage
                }
                true
            } ?: false
        }
    }
}
