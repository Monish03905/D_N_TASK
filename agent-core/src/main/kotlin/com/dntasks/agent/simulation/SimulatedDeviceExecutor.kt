package com.dntasks.agent.simulation

import com.dntasks.agent.executor.DeviceActionExecutor
import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree
import com.dntasks.agent.model.VoiceAuthResult
import com.dntasks.agent.voice.KeyguardUnlockBridge

/**
 * Deterministic in-memory Android device simulator for testing multi-step flows,
 * Keyguard unlock transitions, scroll recovery, and third-party app navigation without hardware.
 */
class SimulatedDeviceExecutor(
    initialLocked: Boolean = true,
    private val allowKeyguardTrustUnlock: Boolean = true,
    private val requireScrollBeforeInstallVisible: Boolean = false
) : DeviceActionExecutor, KeyguardUnlockBridge {

    private enum class ScreenState {
        LOCKED,
        HOME,
        PLAY_STORE_HOME,
        PLAY_STORE_SEARCH_INPUT,
        PLAY_STORE_RESULTS,
        NOTION_HOME,
        WHATSAPP_HOME,
        WHATSAPP_SEARCH,
        WHATSAPP_CHAT,
        MAPS_HOME,
        SETTINGS_HOME
    }

    var isLocked: Boolean = initialLocked
        private set

    var credentialFallbackTriggered: Boolean = false
        private set

    private var screenState: ScreenState = if (initialLocked) ScreenState.LOCKED else ScreenState.HOME
    private var activeSearchQuery: String = "Notion"
    private var isAppInstalled: Boolean = false
    private var hasScrolledOnResults: Boolean = !requireScrollBeforeInstallVisible
    private var activeContact: String = "Priya"
    private var composedMessage: String? = null
    private var sentMessage: String? = null

    val actionLog = mutableListOf<String>()

    override fun isDeviceLocked(): Boolean = isLocked

    override fun dismissKeyguardWithTrust(authResult: VoiceAuthResult): Boolean {
        if (!authResult.isAuthenticated || !allowKeyguardTrustUnlock) {
            return false
        }
        isLocked = false
        screenState = ScreenState.HOME
        actionLog += "KEYGUARD_DISMISSED(${authResult.similarityScore})"
        return true
    }

    override fun requestCredentialFallback(): Boolean {
        credentialFallbackTriggered = true
        actionLog += "CREDENTIAL_FALLBACK_REQUESTED"
        return true
    }

    override suspend fun currentUiTree(): UiTree = when (screenState) {
        ScreenState.LOCKED -> SimulatedUiScenarios.lockScreen()
        ScreenState.HOME -> SimulatedUiScenarios.homeLauncher()
        ScreenState.PLAY_STORE_HOME -> SimulatedUiScenarios.playStoreHome()
        ScreenState.PLAY_STORE_SEARCH_INPUT -> SimulatedUiScenarios.playStoreSearchInput()
        ScreenState.PLAY_STORE_RESULTS -> SimulatedUiScenarios.playStoreSearchResults(
            query = activeSearchQuery,
            installed = isAppInstalled,
            scrolled = hasScrolledOnResults
        )
        ScreenState.NOTION_HOME -> SimulatedUiScenarios.notionNotesHome()
        ScreenState.WHATSAPP_HOME -> SimulatedUiScenarios.whatsappHome()
        ScreenState.WHATSAPP_SEARCH -> SimulatedUiScenarios.whatsappSearch(activeContact)
        ScreenState.WHATSAPP_CHAT -> SimulatedUiScenarios.whatsappChat(activeContact, sentMessage)
        ScreenState.MAPS_HOME -> SimulatedUiScenarios.mapsNavigationHome()
        ScreenState.SETTINGS_HOME -> SimulatedUiScenarios.settingsHome()
    }

    override suspend fun launchApp(packageName: String): Boolean {
        if (isLocked) return false
        actionLog += "LAUNCH_APP($packageName)"
        screenState = when (packageName) {
            "com.android.vending" -> ScreenState.PLAY_STORE_HOME
            "notion.id" -> ScreenState.NOTION_HOME
            "com.whatsapp" -> ScreenState.WHATSAPP_HOME
            "com.google.android.apps.maps" -> ScreenState.MAPS_HOME
            "com.android.settings" -> ScreenState.SETTINGS_HOME
            else -> ScreenState.HOME
        }
        return screenState != ScreenState.HOME || packageName == "com.android.launcher3"
    }

    override suspend fun clickNode(node: UiNode): Boolean {
        if (isLocked) return false
        actionLog += "CLICK(${node.nodeId})"
        when (node.nodeId) {
            "vending_search_bar_btn" -> screenState = ScreenState.PLAY_STORE_SEARCH_INPUT
            "vending_action_button_wrapper", "vending_action_button_label" -> {
                isAppInstalled = true
                actionLog += "APP_INSTALLED($activeSearchQuery)"
            }
            "wa_search_icon" -> screenState = ScreenState.WHATSAPP_SEARCH
            "wa_contact_row", "wa_contact_name" -> screenState = ScreenState.WHATSAPP_CHAT
            "wa_send_btn" -> {
                sentMessage = composedMessage
                actionLog += "MESSAGE_SENT($activeContact:${sentMessage.orEmpty()})"
            }
            "home_play_store_icon" -> screenState = ScreenState.PLAY_STORE_HOME
            "home_whatsapp_icon" -> screenState = ScreenState.WHATSAPP_HOME
        }
        return true
    }

    override suspend fun clickCoordinates(bounds: UiBounds): Boolean {
        if (isLocked) return false
        actionLog += "CLICK_COORDS(${bounds.centerX},${bounds.centerY})"
        return true
    }

    override suspend fun setText(node: UiNode, text: String): Boolean {
        if (isLocked || !node.isEditable) return false
        actionLog += "SET_TEXT(${node.nodeId}='$text')"
        when (node.nodeId) {
            "vending_search_edit" -> {
                activeSearchQuery = text
                screenState = ScreenState.PLAY_STORE_RESULTS
            }
            "wa_search_input" -> {
                activeContact = text
                screenState = ScreenState.WHATSAPP_SEARCH
            }
            "wa_message_entry" -> {
                composedMessage = text
            }
        }
        return true
    }

    override suspend fun scrollForward(): Boolean {
        if (isLocked) return false
        actionLog += "SCROLL_FORWARD"
        if (screenState == ScreenState.PLAY_STORE_RESULTS) {
            hasScrolledOnResults = true
        }
        return true
    }

    override suspend fun scrollBackward(): Boolean {
        if (isLocked) return false
        actionLog += "SCROLL_BACKWARD"
        return true
    }

    override suspend fun navigateBack(): Boolean {
        if (isLocked) return false
        actionLog += "NAVIGATE_BACK"
        screenState = ScreenState.HOME
        return true
    }

    override suspend fun navigateHome(): Boolean {
        if (isLocked) return false
        actionLog += "NAVIGATE_HOME"
        screenState = ScreenState.HOME
        return true
    }

    override suspend fun waitMs(durationMs: Long) {
        // Deterministic zero-cost wait in simulation mode.
    }

    fun getLastSentMessage(): String? = sentMessage
    fun isTargetAppInstalled(): Boolean = isAppInstalled
}
