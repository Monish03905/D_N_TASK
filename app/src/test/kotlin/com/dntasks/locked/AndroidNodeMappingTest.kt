package com.dntasks.locked

import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree
import com.dntasks.agent.perception.NodeMatcher
import com.dntasks.agent.model.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AndroidNodeMappingTest {

    @Test
    fun `android package ui tree resolves clickable play store install container`() {
        val tree = UiTree(
            packageName = "com.android.vending",
            windowTitle = "Notion",
            root = UiNode(
                nodeId = "root",
                className = "android.widget.FrameLayout",
                packageName = "com.android.vending",
                children = listOf(
                    UiNode(
                        nodeId = "btn-install",
                        className = "android.widget.Button",
                        packageName = "com.android.vending",
                        isClickable = true,
                        bounds = UiBounds(50, 400, 950, 500),
                        children = listOf(
                            UiNode(
                                nodeId = "txt-install",
                                className = "android.widget.TextView",
                                packageName = "com.android.vending",
                                text = "Install",
                                bounds = UiBounds(400, 420, 600, 480)
                            )
                        )
                    )
                )
            )
        )

        val match = NodeMatcher().findBestMatch(tree, "Install", ActionType.CLICK_ELEMENT)
        assertNotNull(match)
        assertEquals("btn-install", match?.node?.nodeId)
    }
}
