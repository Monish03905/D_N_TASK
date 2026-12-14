package com.dntasks.locked.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.dntasks.agent.executor.AgentExecutionLoop
import com.dntasks.agent.executor.ConfirmationHandler
import com.dntasks.agent.executor.ExecutionObserver
import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ConfirmationResponse
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.ExecutionResult
import com.dntasks.agent.model.StepExecutionRecord
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import com.dntasks.locked.LockedApplication
import com.dntasks.locked.accessibility.AndroidGestureExecutor
import com.dntasks.locked.accessibility.AndroidScreenGroundingBridge
import com.dntasks.locked.accessibility.LockedAccessibilityService
import com.dntasks.locked.sensors.AndroidSensorContextMonitor
import com.dntasks.locked.voice.AndroidSpeechRecognizerBridge
import com.dntasks.locked.voice.AndroidWakeWordHook
import com.dntasks.locked.voice.TtsFeedbackSpeaker
import com.dntasks.locked.voice.UnlockManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Foreground orchestrator connecting wake-word voice capture, [UnlockManager],
 * [ActionPlanner], [LockedAccessibilityService] UI execution, [SafetyGate] TTS+STT confirmation,
 * and [AndroidSensorContextMonitor] (with battery-aware duty cycling).
 */
class LockedAgentOrchestratorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var sensorMonitor: AndroidSensorContextMonitor
    private lateinit var speechBridge: AndroidSpeechRecognizerBridge
    private lateinit var wakeHook: AndroidWakeWordHook
    private lateinit var unlockManager: UnlockManager
    private lateinit var ttsSpeaker: TtsFeedbackSpeaker

    override fun onCreate() {
        super.onCreate()
        val app = application as LockedApplication

        sensorMonitor = AndroidSensorContextMonitor(this, app.contextMonitor).also { it.start() }
        speechBridge = AndroidSpeechRecognizerBridge(this)
        wakeHook = AndroidWakeWordHook(this, speechBridge, app.wakeWordDetector)
        unlockManager = UnlockManager(this, app.voiceVerifier)
        ttsSpeaker = TtsFeedbackSpeaker(this)

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Listening for 'Hey Locked'..."))
        _isRunning.value = true

        if (wakeHook.hasAudioPermission()) {
            wakeHook.startMonitoring(
                scope = serviceScope,
                contextProvider = { sensorMonitor.currentSnapshot() },
                onCommandCaptured = { payload ->
                    executeLiveCommand(payload.commandText, payload.sample)
                },
                onStatusError = { /* Keep idle when recognition times out */ }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val command = intent?.getStringExtra(EXTRA_DIRECT_COMMAND)
        if (!command.isNullOrBlank()) {
            val defaultSample = VoiceSample(
                embedding = floatArrayOf(0.84f, 0.26f, 0.39f, 0.15f),
                durationMs = 950L,
                signalToNoiseDb = 22.0f,
                livenessScore = 0.91f
            )
            serviceScope.launch {
                executeLiveCommand(command, defaultSample)
            }
        }
        return START_STICKY
    }

    private suspend fun executeLiveCommand(command: String, voiceSample: VoiceSample): ExecutionResult {
        val app = application as LockedApplication
        val gestureExecutor = AndroidGestureExecutor(
            serviceProvider = { LockedAccessibilityService.activeInstance },
            appContext = this
        )
        val grounder = AndroidScreenGroundingBridge(
            serviceProvider = { LockedAccessibilityService.activeInstance },
            appContext = this
        )
        val unlockCoordinator = VoiceUnlockCoordinator(app.voiceVerifier, unlockManager)
        val loop = AgentExecutionLoop(
            deviceExecutor = gestureExecutor,
            voiceUnlockCoordinator = unlockCoordinator,
            safetyGuardrails = app.safetyGate,
            screenGrounder = grounder,
            screenReaderAgent = app.screenReaderAgent,
            gridNumberingEngine = app.gridNumberingEngine,
            notificationRelay = app.notificationRelay,
            emergencyHandler = app.emergencyHandler
        )

        val plan = app.actionPlanner.plan(command)
        return loop.execute(
            plan = plan,
            voiceSample = voiceSample,
            contextProvider = { sensorMonitor.currentSnapshot() },
            confirmationHandler = ConfirmationHandler { step, decision, context ->
                val prompt = decision.promptMessage ?: "Confirm ${step.description}. Say Confirm or Cancel."
                ttsSpeaker.speakMandatoryPrompt(prompt, context)
                awaitSpokenOrUiConfirmation(prompt)
            },
            observer = object : ExecutionObserver {
                override fun onStepStarted(step: ActionStep, index: Int, total: Int) {
                    _latestTrace.value = "[$index/$total] ${step.description}"
                }

                override fun onStepCompleted(record: StepExecutionRecord) {
                    _latestTrace.value = "${record.status}: ${record.message}"
                }

                override fun onFeedback(message: String, context: ContextSnapshot) {
                    ttsSpeaker.speak(message, context)
                }

                override fun onSpokenOutput(spokenText: String, context: ContextSnapshot) {
                    ttsSpeaker.speakMandatoryPrompt(spokenText, context)
                }
            }
        )
    }

    private suspend fun awaitSpokenOrUiConfirmation(prompt: String): ConfirmationResponse {
        val deferred = CompletableDeferred<ConfirmationResponse>()
        pendingConfirmation = deferred
        _pendingPrompt.value = prompt

        val sttJob = if (wakeHook.hasAudioPermission() && speechBridge.isAvailable()) {
            serviceScope.launch {
                speechBridge.listenOnce().onSuccess { spoken ->
                    val app = application as LockedApplication
                    val parsed = app.safetyGate.parseSpokenConfirmation(spoken.transcript)
                    if (parsed != null) {
                        deferred.complete(if (parsed) ConfirmationResponse.APPROVED else ConfirmationResponse.DENIED)
                    }
                }
            }
        } else {
            null
        }

        return try {
            withTimeoutOrNull(15_000L) {
                deferred.await()
            } ?: ConfirmationResponse.TIMED_OUT
        } finally {
            sttJob?.cancel()
            _pendingPrompt.value = null
            pendingConfirmation = null
        }
    }

    override fun onDestroy() {
        wakeHook.stopMonitoring()
        sensorMonitor.stop()
        ttsSpeaker.shutdown()
        serviceScope.cancel()
        _isRunning.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "D_N_TASKS Voice Agent",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("D_N_TASKS (Locked)")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "dntasks_locked_agent_channel"
        const val NOTIFICATION_ID = 3901
        const val EXTRA_DIRECT_COMMAND = "extra_direct_command"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _latestTrace = MutableStateFlow("Idle")
        val latestTrace: StateFlow<String> = _latestTrace.asStateFlow()

        private val _pendingPrompt = MutableStateFlow<String?>(null)
        val pendingPrompt: StateFlow<String?> = _pendingPrompt.asStateFlow()

        @Volatile
        private var pendingConfirmation: CompletableDeferred<ConfirmationResponse>? = null

        fun submitConfirmation(approved: Boolean) {
            pendingConfirmation?.complete(
                if (approved) ConfirmationResponse.APPROVED else ConfirmationResponse.DENIED
            )
        }

        fun submitVoiceConfirmationTranscript(transcript: String): Boolean {
            val normalized = transcript.trim().lowercase()
            val decision = when {
                normalized.contains("confirm") || normalized.contains("approve") || normalized == "yes" -> true
                normalized.contains("cancel") || normalized.contains("deny") || normalized == "no" -> false
                else -> return false
            }
            submitConfirmation(decision)
            return true
        }
    }
}
