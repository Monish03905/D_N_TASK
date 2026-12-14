package com.dntasks.agent.simulation

import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

object SimulatedUiScenarios {

    fun lockScreen(): UiTree = UiTree(
        packageName = "com.android.systemui",
        windowTitle = "Keyguard",
        isDeviceLocked = true,
        root = UiNode(
            nodeId = "lock_root",
            className = "android.widget.FrameLayout",
            packageName = "com.android.systemui",
            children = listOf(
                UiNode(
                    nodeId = "lock_clock",
                    className = "android.widget.TextView",
                    packageName = "com.android.systemui",
                    text = "15:45",
                    bounds = UiBounds(340, 260, 740, 420)
                ),
                UiNode(
                    nodeId = "lock_status",
                    className = "android.widget.TextView",
                    packageName = "com.android.systemui",
                    text = "Swipe or verify voiceprint to unlock",
                    bounds = UiBounds(200, 1900, 880, 1980)
                )
            )
        )
    )

    fun homeLauncher(): UiTree = UiTree(
        packageName = "com.android.launcher3",
        windowTitle = "Home",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "home_root",
            className = "android.widget.FrameLayout",
            packageName = "com.android.launcher3",
            children = listOf(
                UiNode(
                    nodeId = "home_play_store_icon",
                    className = "android.widget.TextView",
                    packageName = "com.android.launcher3",
                    text = "Play Store",
                    contentDescription = "Play Store",
                    isClickable = true,
                    bounds = UiBounds(120, 1400, 320, 1600)
                ),
                UiNode(
                    nodeId = "home_whatsapp_icon",
                    className = "android.widget.TextView",
                    packageName = "com.android.launcher3",
                    text = "WhatsApp",
                    contentDescription = "WhatsApp",
                    isClickable = true,
                    bounds = UiBounds(400, 1400, 600, 1600)
                )
            )
        )
    )

    fun playStoreHome(): UiTree = UiTree(
        packageName = "com.android.vending",
        windowTitle = "Google Play Store",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "vending_root",
            className = "android.widget.FrameLayout",
            packageName = "com.android.vending",
            children = listOf(
                UiNode(
                    nodeId = "vending_search_bar_btn",
                    className = "android.widget.FrameLayout",
                    packageName = "com.android.vending",
                    viewIdResourceName = "com.android.vending:id/search_bar",
                    contentDescription = "Search apps & games",
                    isClickable = true,
                    bounds = UiBounds(48, 110, 1032, 220),
                    children = listOf(
                        UiNode(
                            nodeId = "vending_search_bar_label",
                            className = "android.widget.TextView",
                            packageName = "com.android.vending",
                            text = "Search",
                            bounds = UiBounds(140, 130, 600, 200)
                        )
                    )
                )
            )
        )
    )

    fun playStoreSearchInput(): UiTree = UiTree(
        packageName = "com.android.vending",
        windowTitle = "Search Google Play",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "vending_search_root",
            className = "android.widget.FrameLayout",
            packageName = "com.android.vending",
            children = listOf(
                UiNode(
                    nodeId = "vending_search_edit",
                    className = "android.widget.EditText",
                    packageName = "com.android.vending",
                    viewIdResourceName = "com.android.vending:id/search_box_text_input",
                    hintText = "Search apps & games",
                    isEditable = true,
                    isFocused = true,
                    bounds = UiBounds(120, 110, 960, 220)
                )
            )
        )
    )

    fun playStoreSearchResults(
        query: String,
        installed: Boolean = false,
        scrolled: Boolean = true
    ): UiTree {
        val children = mutableListOf(
            UiNode(
                nodeId = "vending_result_title",
                className = "android.widget.TextView",
                packageName = "com.android.vending",
                text = query,
                bounds = UiBounds(260, 320, 740, 390)
            )
        )
        if (scrolled) {
            children += UiNode(
                nodeId = "vending_action_button_wrapper",
                className = "android.widget.Button",
                packageName = "com.android.vending",
                viewIdResourceName = "com.android.vending:id/install_button",
                isClickable = true,
                bounds = UiBounds(64, 460, 1016, 560),
                children = listOf(
                    UiNode(
                        nodeId = "vending_action_button_label",
                        className = "android.widget.TextView",
                        packageName = "com.android.vending",
                        text = if (installed) "Installed" else "Install",
                        bounds = UiBounds(400, 480, 680, 540)
                    )
                )
            )
        }
        return UiTree(
            packageName = "com.android.vending",
            windowTitle = "$query - Google Play",
            isDeviceLocked = false,
            root = UiNode(
                nodeId = "vending_results_root",
                className = "android.widget.ScrollView",
                packageName = "com.android.vending",
                isScrollable = true,
                children = children
            )
        )
    }

    fun notionNotesHome(): UiTree = UiTree(
        packageName = "notion.id",
        windowTitle = "Notion - Notes",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "notion_root",
            className = "android.widget.FrameLayout",
            packageName = "notion.id",
            children = listOf(
                UiNode(
                    nodeId = "notion_header",
                    className = "android.widget.TextView",
                    packageName = "notion.id",
                    text = "Notes",
                    bounds = UiBounds(64, 140, 420, 220)
                ),
                UiNode(
                    nodeId = "notion_quick_note",
                    className = "android.widget.Button",
                    packageName = "notion.id",
                    text = "New Note",
                    isClickable = true,
                    bounds = UiBounds(64, 300, 520, 400)
                )
            )
        )
    )

    fun whatsappHome(): UiTree = UiTree(
        packageName = "com.whatsapp",
        windowTitle = "WhatsApp",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "wa_root",
            className = "android.widget.FrameLayout",
            packageName = "com.whatsapp",
            children = listOf(
                UiNode(
                    nodeId = "wa_search_icon",
                    className = "android.widget.ImageButton",
                    packageName = "com.whatsapp",
                    contentDescription = "Search",
                    isClickable = true,
                    bounds = UiBounds(840, 120, 960, 220)
                )
            )
        )
    )

    fun whatsappSearch(contact: String = "Priya"): UiTree = UiTree(
        packageName = "com.whatsapp",
        windowTitle = "WhatsApp Search",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "wa_search_root",
            className = "android.widget.FrameLayout",
            packageName = "com.whatsapp",
            children = listOf(
                UiNode(
                    nodeId = "wa_search_input",
                    className = "android.widget.EditText",
                    packageName = "com.whatsapp",
                    hintText = "Search",
                    isEditable = true,
                    bounds = UiBounds(120, 120, 960, 220)
                ),
                UiNode(
                    nodeId = "wa_contact_row",
                    className = "android.widget.LinearLayout",
                    packageName = "com.whatsapp",
                    isClickable = true,
                    bounds = UiBounds(32, 300, 1048, 440),
                    children = listOf(
                        UiNode(
                            nodeId = "wa_contact_name",
                            className = "android.widget.TextView",
                            packageName = "com.whatsapp",
                            text = contact,
                            bounds = UiBounds(180, 330, 500, 400)
                        )
                    )
                )
            )
        )
    )

    fun whatsappChat(contact: String = "Priya", sentMessage: String? = null): UiTree {
        val children = mutableListOf(
            UiNode(
                nodeId = "wa_chat_title",
                className = "android.widget.TextView",
                packageName = "com.whatsapp",
                text = contact,
                bounds = UiBounds(160, 120, 520, 200)
            ),
            UiNode(
                nodeId = "wa_message_entry",
                className = "android.widget.EditText",
                packageName = "com.whatsapp",
                hintText = "Message",
                isEditable = true,
                bounds = UiBounds(64, 2120, 860, 2240)
            ),
            UiNode(
                nodeId = "wa_send_btn",
                className = "android.widget.ImageButton",
                packageName = "com.whatsapp",
                contentDescription = "Send",
                isClickable = true,
                bounds = UiBounds(880, 2120, 1016, 2240)
            )
        )
        if (!sentMessage.isNullOrBlank()) {
            children += UiNode(
                nodeId = "wa_sent_bubble",
                className = "android.widget.TextView",
                packageName = "com.whatsapp",
                text = sentMessage,
                bounds = UiBounds(320, 1800, 1000, 1920)
            )
        }
        return UiTree(
            packageName = "com.whatsapp",
            windowTitle = "Chat - $contact",
            isDeviceLocked = false,
            root = UiNode(
                nodeId = "wa_chat_root",
                className = "android.widget.FrameLayout",
                packageName = "com.whatsapp",
                children = children
            )
        )
    }

    fun unlabeledIconScreen(): UiTree = UiTree(
        packageName = "com.custom.canvasapp",
        windowTitle = "Custom Canvas App",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "canvas_root",
            className = "android.widget.FrameLayout",
            packageName = "com.custom.canvasapp",
            children = listOf(
                UiNode(
                    nodeId = "unlabeled_top_search",
                    className = "android.widget.ImageButton",
                    packageName = "com.custom.canvasapp",
                    isClickable = true,
                    bounds = UiBounds(900, 120, 1010, 220)
                ),
                UiNode(
                    nodeId = "unlabeled_fab_compose",
                    className = "com.google.android.material.floatingactionbutton.FloatingActionButton",
                    packageName = "com.custom.canvasapp",
                    isClickable = true,
                    bounds = UiBounds(860, 2020, 1010, 2170)
                )
            )
        )
    )

    fun mapsNavigationHome(): UiTree = UiTree(
        packageName = "com.google.android.apps.maps",
        windowTitle = "Google Maps",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "maps_root",
            className = "android.widget.FrameLayout",
            packageName = "com.google.android.apps.maps",
            children = listOf(
                UiNode(
                    nodeId = "maps_eta_banner",
                    className = "android.widget.TextView",
                    packageName = "com.google.android.apps.maps",
                    text = "18 min to Office via Outer Ring Rd",
                    bounds = UiBounds(64, 180, 960, 260)
                ),
                UiNode(
                    nodeId = "maps_start_btn",
                    className = "android.widget.Button",
                    packageName = "com.google.android.apps.maps",
                    text = "Start Navigation",
                    isClickable = true,
                    bounds = UiBounds(64, 1950, 540, 2070)
                )
            )
        )
    )

    fun settingsHome(): UiTree = UiTree(
        packageName = "com.android.settings",
        windowTitle = "Settings",
        isDeviceLocked = false,
        root = UiNode(
            nodeId = "settings_root",
            className = "android.widget.FrameLayout",
            packageName = "com.android.settings",
            children = listOf(
                UiNode(
                    nodeId = "settings_dnd",
                    className = "android.widget.TextView",
                    packageName = "com.android.settings",
                    text = "Do Not Disturb: Ready",
                    bounds = UiBounds(64, 240, 820, 320)
                )
            )
        )
    )
}
