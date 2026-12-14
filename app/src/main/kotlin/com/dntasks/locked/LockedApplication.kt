package com.dntasks.locked

import android.app.Application
import com.dntasks.agent.accessibility.ScreenReaderAgent
import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.emergency.EmergencyHandler
import com.dntasks.agent.model.VoiceprintProfile
import com.dntasks.agent.notifications.NotificationRelay
import com.dntasks.agent.notifications.NotificationReplyBridge
import com.dntasks.agent.perception.GridNumberingEngine
import com.dntasks.agent.planner.ActionPlanner
import com.dntasks.agent.planner.SafetyGate
import com.dntasks.agent.routines.RoutineManager
import com.dntasks.agent.voice.AcousticVoiceprintVerifier
import com.dntasks.agent.voice.PhraseWakeWordDetector
import com.dntasks.locked.emergency.AndroidEmergencyHandler
import com.dntasks.locked.notifications.NotificationRelayService

class LockedApplication : Application() {

    val voiceVerifier: AcousticVoiceprintVerifier by lazy {
        AcousticVoiceprintVerifier().apply {
            enroll(
                VoiceprintProfile(
                    ownerId = "owner-primary",
                    displayName = "Monish",
                    referenceEmbedding = floatArrayOf(0.85f, 0.25f, 0.40f, 0.15f)
                )
            )
        }
    }

    val wakeWordDetector: PhraseWakeWordDetector by lazy { PhraseWakeWordDetector() }
    val contextMonitor: AdaptiveContextMonitor by lazy { AdaptiveContextMonitor() }
    val routineManager: RoutineManager by lazy { RoutineManager() }
    val actionPlanner: ActionPlanner by lazy { ActionPlanner(routineManager = routineManager) }
    val safetyGate: SafetyGate by lazy { SafetyGate() }
    val screenReaderAgent: ScreenReaderAgent by lazy { ScreenReaderAgent() }
    val gridNumberingEngine: GridNumberingEngine by lazy { GridNumberingEngine() }

    val notificationRelay: NotificationRelay by lazy {
        NotificationRelay(
            replyBridge = object : NotificationReplyBridge {
                override suspend fun sendReply(notificationId: String, replyText: String): Boolean {
                    return NotificationRelayService.activeInstance?.sendReply(notificationId, replyText) ?: false
                }
            }
        )
    }

    val emergencyHandler: EmergencyHandler by lazy {
        EmergencyHandler(dispatcher = AndroidEmergencyHandler(this))
    }
}
