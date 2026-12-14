package com.dntasks.locked.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dntasks.agent.executor.AgentExecutionLoop
import com.dntasks.agent.executor.ConfirmationHandler
import com.dntasks.agent.executor.ExecutionObserver
import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ConfirmationResponse
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.ExecutionResult
import com.dntasks.agent.model.SensorTelemetry
import com.dntasks.agent.model.StepExecutionRecord
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceprintProfile
import com.dntasks.agent.simulation.SimulatedDeviceExecutor
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import com.dntasks.locked.LockedApplication
import com.dntasks.locked.accessibility.LockedAccessibilityService
import com.dntasks.locked.sensors.AndroidSensorContextMonitor
import com.dntasks.locked.service.LockedAgentOrchestratorService
import com.dntasks.locked.voice.AndroidSpeechRecognizerBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AgentUiState(
    val commandInput: String = "Unlock my phone, search for Notion on the Play Store, install it, and open my notes",
    val isSimulationMode: Boolean = true,
    val simulateLockedPhone: Boolean = true,
    val simulateReplayAttack: Boolean = false,
    val simulateDrivingContext: Boolean = false,
    val simulateInPocket: Boolean = false,
    val voiceEnrolled: Boolean = true,
    val isExecuting: Boolean = false,
    val isListeningSpeech: Boolean = false,
    val accessibilityConnected: Boolean = false,
    val serviceRunning: Boolean = false,
    val contextSummary: String = "STATIONARY | VISUAL_AND_CHIME",
    val stepLogs: List<String> = emptyList(),
    val lastResultSummary: String? = null,
    val pendingConfirmationPrompt: String? = null
)

class AgentViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LockedApplication
    private val sensorMonitor = AndroidSensorContextMonitor(application, app.contextMonitor)
    private val speechBridge = AndroidSpeechRecognizerBridge(application)

    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    private var simConfirmationDeferred: CompletableDeferred<ConfirmationResponse>? = null

    init {
        sensorMonitor.start()
        viewModelScope.launch {
            LockedAccessibilityService.isConnected.collect { connected ->
                _uiState.update { it.copy(accessibilityConnected = connected) }
            }
        }
        viewModelScope.launch {
            LockedAgentOrchestratorService.isRunning.collect { running ->
                _uiState.update { it.copy(serviceRunning = running) }
            }
        }
        viewModelScope.launch {
            sensorMonitor.snapshot.collect { snap ->
                _uiState.update { it.copy(contextSummary = "${snap.motionState} | ${snap.feedbackMode}") }
            }
        }
        viewModelScope.launch {
            LockedAgentOrchestratorService.latestTrace.collect { trace ->
                if (!_uiState.value.isSimulationMode && trace != "Idle") {
                    appendLog("[LIVE] $trace")
                }
            }
        }
        viewModelScope.launch {
            LockedAgentOrchestratorService.pendingPrompt.collect { prompt ->
                if (!_uiState.value.isSimulationMode) {
                    _uiState.update { it.copy(pendingConfirmationPrompt = prompt) }
                }
            }
        }
    }

    fun updateCommand(text: String) {
        _uiState.update { it.copy(commandInput = text) }
    }

    fun setSimulationMode(enabled: Boolean) {
        _uiState.update { it.copy(isSimulationMode = enabled) }
    }

    fun setSimulateLocked(locked: Boolean) {
        _uiState.update { it.copy(simulateLockedPhone = locked) }
    }

    fun setSimulateReplayAttack(replay: Boolean) {
        _uiState.update { it.copy(simulateReplayAttack = replay) }
    }

    fun setDrivingContext(driving: Boolean) {
        sensorMonitor.setDrivingHint(driving)
        _uiState.update { it.copy(simulateDrivingContext = driving) }
    }

    fun setSimulateInPocket(inPocket: Boolean) {
        _uiState.update { it.copy(simulateInPocket = inPocket) }
    }

    fun enrollOwnerVoice() {
        viewModelScope.launch {
            _uiState.update { it.copy(isListeningSpeech = true) }
            val result = speechBridge.listenOnce()
            result.onSuccess { captured ->
                val snrNorm = (captured.estimatedSnrDb / 32f).coerceIn(0.2f, 1.0f)
                val durNorm = (captured.durationMs.toFloat() / 2000f).coerceIn(0.2f, 1.0f)
                val profile = VoiceprintProfile(
                    ownerId = "owner-primary",
                    displayName = "Monish",
                    referenceEmbedding = floatArrayOf(0.85f, snrNorm * 0.35f, durNorm * 0.45f, 0.15f)
                )
                app.voiceVerifier.enroll(profile)
                _uiState.update {
                    it.copy(
                        isListeningSpeech = false,
                        voiceEnrolled = true,
                        stepLogs = it.stepLogs + "Enrolled owner voiceprint from '${captured.transcript}' (SNR=${"%.1f".format(captured.estimatedSnrDb)} dB)"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isListeningSpeech = false,
                        stepLogs = it.stepLogs + "Voice enrollment error: ${err.message}"
                    )
                }
            }
        }
    }

    fun captureVoiceCommand() {
        viewModelScope.launch {
            _uiState.update { it.copy(isListeningSpeech = true) }
            val result = speechBridge.listenOnce()
            result.onSuccess { captured ->
                val cleaned = app.wakeWordDetector.stripWakePhrase(captured.transcript)
                _uiState.update {
                    it.copy(
                        isListeningSpeech = false,
                        commandInput = cleaned.ifBlank { captured.transcript }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isListeningSpeech = false,
                        stepLogs = it.stepLogs + "Voice capture error: ${err.message}"
                    )
                }
            }
        }
    }

    fun executeCommand() {
        val state = _uiState.value
        val command = state.commandInput.trim()
        if (command.isEmpty() || state.isExecuting) return

        if (state.isSimulationMode) {
            runInSimulation(command, state)
        } else {
            val intent = Intent(app, LockedAgentOrchestratorService::class.java).apply {
                putExtra(LockedAgentOrchestratorService.EXTRA_DIRECT_COMMAND, command)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
            _uiState.update {
                it.copy(
                    stepLogs = listOf("Dispatched command to Live Accessibility Orchestrator: \"$command\""),
                    lastResultSummary = "Running on live Android UI..."
                )
            }
        }
    }

    fun submitConfirmation(approved: Boolean) {
        val deferred = simConfirmationDeferred
        if (deferred != null) {
            deferred.complete(if (approved) ConfirmationResponse.APPROVED else ConfirmationResponse.DENIED)
            simConfirmationDeferred = null
            _uiState.update { it.copy(pendingConfirmationPrompt = null) }
        } else {
            LockedAgentOrchestratorService.submitConfirmation(approved)
        }
    }

    private fun runInSimulation(command: String, state: AgentUiState) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExecuting = true,
                    stepLogs = listOf("Planning command: \"$command\""),
                    lastResultSummary = null
                )
            }

            val simExecutor = SimulatedDeviceExecutor(
                initialLocked = state.simulateLockedPhone,
                requireScrollBeforeInstallVisible = true
            )
            val loop = AgentExecutionLoop(
                deviceExecutor = simExecutor,
                voiceUnlockCoordinator = VoiceUnlockCoordinator(app.voiceVerifier, simExecutor),
                safetyGuardrails = app.safetyGuardrails,
                stepDelayMs = 120L
            )
            val plan = app.actionPlanner.plan(command)
            val sample = if (state.simulateReplayAttack) {
                VoiceSample(
                    embedding = floatArrayOf(0.85f, 0.25f, 0.40f, 0.15f),
                    durationMs = 900L,
                    signalToNoiseDb = 22f,
                    livenessScore = 0.25f,
                    isReplaySuspected = true
                )
            } else {
                VoiceSample(
                    embedding = floatArrayOf(0.84f, 0.26f, 0.39f, 0.15f),
                    durationMs = 1050L,
                    signalToNoiseDb = 24f,
                    livenessScore = 0.93f
                )
            }

            val contextSnapshot = app.contextMonitor.evaluate(
                SensorTelemetry(
                    proximityNearCm = if (state.simulateInPocket) 0.5f else 10.0f,
                    isScreenOn = !state.simulateInPocket,
                    isDeviceLocked = state.simulateLockedPhone,
                    isInVehicleSpeedHint = state.simulateDrivingContext
                )
            )

            val result: ExecutionResult = loop.execute(
                plan = plan,
                voiceSample = sample,
                contextProvider = { contextSnapshot },
                confirmationHandler = ConfirmationHandler { step, decision, _ ->
                    val deferred = CompletableDeferred<ConfirmationResponse>()
                    simConfirmationDeferred = deferred
                    _uiState.update {
                        it.copy(
                            pendingConfirmationPrompt = decision.promptMessage
                                ?: "Confirm high-risk action: ${step.description}"
                        )
                    }
                    deferred.await()
                },
                observer = object : ExecutionObserver {
                    override fun onStepStarted(step: ActionStep, index: Int, total: Int) {
                        appendLog("[$index/$total] ${step.type}: ${step.description}")
                    }

                    override fun onStepCompleted(record: StepExecutionRecord) {
                        appendLog("   -> ${record.status} (${record.attempts} try): ${record.message}")
                    }

                    override fun onFeedback(message: String, context: ContextSnapshot) {
                        // Track concise trace updates.
                    }
                }
            )

            _uiState.update {
                it.copy(
                    isExecuting = false,
                    lastResultSummary = "${if (result.success) "SUCCESS" else "STOPPED"} (${result.completedSteps}/${result.totalSteps}): ${result.summary}"
                )
            }
        }
    }

    private fun appendLog(line: String) {
        _uiState.update { it.copy(stepLogs = it.stepLogs + line) }
    }

    override fun onCleared() {
        sensorMonitor.stop()
        super.onCleared()
    }
}
