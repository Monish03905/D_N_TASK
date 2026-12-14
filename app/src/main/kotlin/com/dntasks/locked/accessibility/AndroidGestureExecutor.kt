package com.dntasks.locked.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.dntasks.agent.executor.DeviceActionExecutor
import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Executes [DeviceActionExecutor] primitives on a live Android device via
 * [LockedAccessibilityService] and [PackageManager].
 */
class AndroidGestureExecutor(
    private val serviceProvider: () -> LockedAccessibilityService?,
    private val appContext: Context
) : DeviceActionExecutor {

    private val extractor = AccessibilityNodeExtractor()
    private var lastSnapshot: ExtractedTreeSnapshot? = null

    override suspend fun currentUiTree(): UiTree {
        val service = serviceProvider()
            ?: return extractor.extract(null, isDeviceLocked = isKeyguardLocked()).tree
        val snapshot = extractor.extract(
            rootNode = service.rootInActiveWindow,
            isDeviceLocked = isKeyguardLocked(),
            windowTitle = service.latestWindowTitle
        )
        lastSnapshot = snapshot
        return snapshot.tree
    }

    override suspend fun launchApp(packageName: String): Boolean {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        appContext.startActivity(launchIntent)
        LockedAccessibilityService.awaitWindowOrContentUpdate(expectedPackage = packageName, timeoutMs = 2_000L)
        return true
    }

    override suspend fun clickNode(node: UiNode): Boolean {
        val liveNode = lastSnapshot?.liveNodesById?.get(node.nodeId)
        if (liveNode != null && liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            LockedAccessibilityService.awaitWindowOrContentUpdate(timeoutMs = 700L)
            return true
        }
        return if (node.bounds.isValid) clickCoordinates(node.bounds) else false
    }

    override suspend fun clickCoordinates(bounds: UiBounds): Boolean {
        val service = serviceProvider() ?: return false
        if (!bounds.isValid) return false
        val path = Path().apply {
            moveTo(bounds.centerX.toFloat(), bounds.centerY.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        return dispatchGestureAsync(service, gesture)
    }

    override suspend fun setText(node: UiNode, text: String): Boolean {
        val liveNode = lastSnapshot?.liveNodesById?.get(node.nodeId) ?: return false
        liveNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return liveNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    override suspend fun scrollForward(): Boolean {
        val service = serviceProvider() ?: return false
        val scrollable = lastSnapshot?.liveNodesById?.values?.firstOrNull { it.isScrollable && it.isVisibleToUser }
        if (scrollable != null && scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
            return true
        }
        return performSwipe(service, startY = 1700f, endY = 700f)
    }

    override suspend fun scrollBackward(): Boolean {
        val service = serviceProvider() ?: return false
        val scrollable = lastSnapshot?.liveNodesById?.values?.firstOrNull { it.isScrollable && it.isVisibleToUser }
        if (scrollable != null && scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            return true
        }
        return performSwipe(service, startY = 700f, endY = 1700f)
    }

    override suspend fun navigateBack(): Boolean {
        val service = serviceProvider() ?: return false
        return service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    override suspend fun navigateHome(): Boolean {
        val service = serviceProvider() ?: return false
        return service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    }

    override suspend fun waitMs(durationMs: Long) {
        if (durationMs <= 0L) return
        val updated = LockedAccessibilityService.awaitWindowOrContentUpdate(timeoutMs = durationMs)
        if (!updated) {
            delay(durationMs.coerceAtMost(200L))
        }
    }

    private fun isKeyguardLocked(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km?.isKeyguardLocked ?: false
    }

    private suspend fun performSwipe(
        service: LockedAccessibilityService,
        startY: Float,
        endY: Float
    ): Boolean {
        val metrics = appContext.resources.displayMetrics
        val centerX = (metrics.widthPixels / 2f).coerceAtLeast(100f)
        val path = Path().apply {
            moveTo(centerX, startY.coerceIn(100f, metrics.heightPixels - 100f))
            lineTo(centerX, endY.coerceIn(100f, metrics.heightPixels - 100f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
            .build()
        return dispatchGestureAsync(service, gesture)
    }

    private suspend fun dispatchGestureAsync(
        service: LockedAccessibilityService,
        gesture: GestureDescription
    ): Boolean = suspendCancellableCoroutine { cont ->
        val dispatched = service.dispatchGesture(
            gesture,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            null
        )
        if (!dispatched && cont.isActive) {
            cont.resume(false)
        }
    }
}
