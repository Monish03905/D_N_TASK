package com.dntasks.agent.executor

import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

/**
 * Platform-independent device action execution boundary.
 * Implemented by [com.dntasks.locked.accessibility.AndroidGestureExecutor] on Android
 * and by [com.dntasks.agent.simulation.SimulatedDeviceExecutor] in tests/demo runs.
 */
interface DeviceActionExecutor {
    suspend fun currentUiTree(): UiTree
    suspend fun launchApp(packageName: String): Boolean
    suspend fun clickNode(node: UiNode): Boolean
    suspend fun clickCoordinates(bounds: UiBounds): Boolean
    suspend fun setText(node: UiNode, text: String): Boolean
    suspend fun scrollForward(): Boolean
    suspend fun scrollBackward(): Boolean
    suspend fun navigateBack(): Boolean
    suspend fun navigateHome(): Boolean
    suspend fun waitMs(durationMs: Long)
}
