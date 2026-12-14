package com.dntasks.locked.accessibility

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

data class ExtractedTreeSnapshot(
    val tree: UiTree,
    val liveNodesById: Map<String, AccessibilityNodeInfo>
)

/**
 * Traverses an Android [AccessibilityNodeInfo] hierarchy into a pure [UiTree] model
 * while retaining an indexed reference map for native action dispatch.
 */
class AccessibilityNodeExtractor {

    fun extract(
        rootNode: AccessibilityNodeInfo?,
        isDeviceLocked: Boolean,
        windowTitle: String? = null
    ): ExtractedTreeSnapshot {
        if (rootNode == null) {
            val emptyRoot = UiNode(
                nodeId = "empty-root",
                className = "android.view.View",
                packageName = "unknown",
                isVisibleToUser = false,
                isEnabled = false
            )
            return ExtractedTreeSnapshot(
                tree = UiTree(
                    packageName = "unknown",
                    windowTitle = windowTitle,
                    isDeviceLocked = isDeviceLocked,
                    root = emptyRoot
                ),
                liveNodesById = emptyMap()
            )
        }

        val liveMap = linkedMapOf<String, AccessibilityNodeInfo>()
        var counter = 0

        fun mapNode(info: AccessibilityNodeInfo): UiNode {
            val id = "node-${counter++}"
            liveMap[id] = info
            val rect = Rect()
            info.getBoundsInScreen(rect)

            val children = buildList {
                for (i in 0 until info.childCount) {
                    val child = info.getChild(i) ?: continue
                    add(mapNode(child))
                }
            }

            return UiNode(
                nodeId = id,
                className = info.className?.toString() ?: "android.view.View",
                packageName = info.packageName?.toString() ?: "unknown",
                text = info.text?.toString(),
                contentDescription = info.contentDescription?.toString(),
                viewIdResourceName = info.viewIdResourceName,
                bounds = UiBounds(rect.left, rect.top, rect.right, rect.bottom),
                isClickable = info.isClickable,
                isEditable = info.isEditable,
                isScrollable = info.isScrollable,
                isEnabled = info.isEnabled,
                isVisibleToUser = info.isVisibleToUser,
                isFocused = info.isFocused,
                hintText = info.hintText?.toString(),
                children = children
            )
        }

        val mappedRoot = mapNode(rootNode)
        return ExtractedTreeSnapshot(
            tree = UiTree(
                packageName = mappedRoot.packageName,
                windowTitle = windowTitle,
                isDeviceLocked = isDeviceLocked,
                root = mappedRoot
            ),
            liveNodesById = liveMap
        )
    }
}
