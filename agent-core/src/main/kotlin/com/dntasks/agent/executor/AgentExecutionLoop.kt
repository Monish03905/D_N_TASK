package com.dntasks.agent.executor

import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.ConfirmationResponse
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.ExecutionPlan
import com.dntasks.agent.model.ExecutionResult
import com.dntasks.agent.model.SafetyDecision
import com.dntasks.agent.model.StepExecutionRecord
import com.dntasks.agent.model.StepStatus
import com.dntasks.agent.model.UiTree
import com.dntasks.agent.model.UnlockOutcome
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.perception.HybridLocalScreenGrounder
import com.dntasks.agent.perception.LocalScreenGrounder
import com.dntasks.agent.perception.NodeMatcher
import com.dntasks.agent.planner.SafetyGuardrails
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import kotlinx.coroutines.withTimeoutOrNull

fun interface ConfirmationHandler {
    suspend fun confirm(
        step: ActionStep,
        decision: SafetyDecision,
        context: ContextSnapshot
    ): ConfirmationResponse
}

interface ExecutionObserver {
    fun onStepStarted(step: ActionStep, index: Int, total: Int) {}
    fun onStepCompleted(record: StepExecutionRecord) {}
    fun onFeedback(message: String, context: ContextSnapshot) {}
}

/**
 * Executes an [ExecutionPlan] end-to-end against a [DeviceActionExecutor] with:
 * - Voice biometric unlock on locked devices
 * - Safety confirmation gates for high-risk steps
 * - Accessibility tree node matching + local screen grounding fallback
 * - Scroll recovery and post-action UI state verification
 */
class AgentExecutionLoop(
    private val deviceExecutor: DeviceActionExecutor,
    private val voiceUnlockCoordinator: VoiceUnlockCoordinator,
    private val safetyGuardrails: SafetyGuardrails = SafetyGuardrails(),
    private val nodeMatcher: NodeMatcher = NodeMatcher(),
    private val screenGrounder: LocalScreenGrounder = HybridLocalScreenGrounder(),
    private val stepDelayMs: Long = 150L,
    private val confirmationTimeoutMs: Long = 15_000L
) {

    suspend fun execute(
        plan: ExecutionPlan,
        voiceSample: VoiceSample,
        contextProvider: () -> ContextSnapshot,
        confirmationHandler: ConfirmationHandler = ConfirmationHandler { _, _, _ -> ConfirmationResponse.DENIED },
        observer: ExecutionObserver? = null
    ): ExecutionResult {
        if (plan.steps.isEmpty()) {
            return ExecutionResult(
                planId = plan.planId,
                rawUtterance = plan.rawUtterance,
                success = false,
                completedSteps = 0,
                totalSteps = 0,
                records = emptyList(),
                summary = "No actionable steps could be planned from '${plan.rawUtterance}'.",
                abortedReason = "EMPTY_PLAN"
            )
        }

        val records = mutableListOf<StepExecutionRecord>()
        val total = plan.steps.size

        for ((idx, step) in plan.steps.withIndex()) {
            val context = contextProvider()
            observer?.onStepStarted(step, idx + 1, total)

            val safetyDecision = safetyGuardrails.evaluate(step)
            if (safetyDecision.requiresConfirmation) {
                observer?.onFeedback(
                    safetyDecision.promptMessage ?: "Confirmation required for ${step.description}",
                    context
                )
                val approval = withTimeoutOrNull(confirmationTimeoutMs) {
                    confirmationHandler.confirm(step, safetyDecision, context)
                } ?: ConfirmationResponse.TIMED_OUT
                if (approval != ConfirmationResponse.APPROVED) {
                    val deniedRecord = StepExecutionRecord(
                        stepId = step.id,
                        type = step.type,
                        description = step.description,
                        status = StepStatus.FAILED,
                        attempts = 1,
                        message = "Action blocked by safety confirmation gate ($approval)."
                    )
                    records += deniedRecord
                    observer?.onStepCompleted(deniedRecord)
                    return ExecutionResult(
                        planId = plan.planId,
                        rawUtterance = plan.rawUtterance,
                        success = false,
                        completedSteps = records.count { it.status == StepStatus.SUCCEEDED },
                        totalSteps = total,
                        records = records,
                        summary = "Aborted at '${step.description}' due to safety confirmation ($approval).",
                        abortedReason = "CONFIRMATION_$approval"
                    )
                }
            }

            val record = withTimeoutOrNull(step.timeoutMs) {
                runSingleStepWithRecovery(step, voiceSample, context)
            } ?: StepExecutionRecord(
                stepId = step.id,
                type = step.type,
                description = step.description,
                status = StepStatus.FAILED,
                attempts = 1,
                message = "Step timed out after ${step.timeoutMs} ms.",
                durationMs = step.timeoutMs
            )
            records += record
            observer?.onStepCompleted(record)

            if (record.status == StepStatus.FAILED) {
                return ExecutionResult(
                    planId = plan.planId,
                    rawUtterance = plan.rawUtterance,
                    success = false,
                    completedSteps = records.count { it.status == StepStatus.SUCCEEDED },
                    totalSteps = total,
                    records = records,
                    summary = "Failed at step '${step.description}': ${record.message}",
                    abortedReason = record.message
                )
            }

            observer?.onFeedback("Completed: ${step.description}", context)
            if (stepDelayMs > 0L) {
                deviceExecutor.waitMs(stepDelayMs)
            }
        }

        return ExecutionResult(
            planId = plan.planId,
            rawUtterance = plan.rawUtterance,
            success = true,
            completedSteps = records.count { it.status == StepStatus.SUCCEEDED },
            totalSteps = total,
            records = records,
            summary = "Executed all $total steps successfully."
        )
    }

    private suspend fun runSingleStepWithRecovery(
        step: ActionStep,
        voiceSample: VoiceSample,
        context: ContextSnapshot
    ): StepExecutionRecord {
        val startMs = System.currentTimeMillis()
        var attempts = 0
        var lastMessage = "Unknown failure"
        var matchedSummary: String? = null
        var usedGrounding = false
        val maxAttempts = (step.maxRetries + 1).coerceAtLeast(1)

        while (attempts < maxAttempts) {
            attempts++
            when (step.type) {
                ActionType.UNLOCK_DEVICE -> {
                    val decision = voiceUnlockCoordinator.unlockIfNeeded(voiceSample, context)
                    val unlocked = decision.outcome == UnlockOutcome.UNLOCKED_BY_VOICE ||
                        decision.outcome == UnlockOutcome.ALREADY_UNLOCKED
                    if (unlocked) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = decision.message,
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = decision.message
                }

                ActionType.OPEN_APP -> {
                    val pkg = step.targetPackage ?: return failedRecord(step, attempts, "Missing target package", startMs)
                    val launched = deviceExecutor.launchApp(pkg)
                    if (launched && verifyPackageIfNeeded(step.expectedPackage ?: pkg)) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Launched $pkg",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = "Failed to launch or verify foreground package $pkg"
                }

                ActionType.SEARCH_UI -> {
                    val tree = deviceExecutor.currentUiTree()
                    val queryText = step.inputText.orEmpty()
                    val searchTarget = step.targetQuery ?: "Search"
                    val match = nodeMatcher.findBestMatch(tree, searchTarget, ActionType.SEARCH_UI)

                    if (match != null) {
                        matchedSummary = "${match.source}: ${match.node.nodeId}"
                        if (!match.node.isEditable && match.node.isClickable) {
                            deviceExecutor.clickNode(match.node)
                            val updatedTree = deviceExecutor.currentUiTree()
                            val inputMatch = nodeMatcher.findBestMatch(updatedTree, searchTarget, ActionType.INPUT_TEXT)
                            if (inputMatch != null && deviceExecutor.setText(inputMatch.node, queryText)) {
                                return StepExecutionRecord(
                                    stepId = step.id,
                                    type = step.type,
                                    description = step.description,
                                    status = StepStatus.SUCCEEDED,
                                    attempts = attempts,
                                    message = "Searched '$queryText'",
                                    matchedNodeSummary = "${inputMatch.source}: ${inputMatch.node.nodeId}",
                                    durationMs = System.currentTimeMillis() - startMs
                                )
                            }
                        } else if (deviceExecutor.setText(match.node, queryText)) {
                            return StepExecutionRecord(
                                stepId = step.id,
                                type = step.type,
                                description = step.description,
                                status = StepStatus.SUCCEEDED,
                                attempts = attempts,
                                message = "Entered search query '$queryText'",
                                matchedNodeSummary = matchedSummary,
                                durationMs = System.currentTimeMillis() - startMs
                            )
                        }
                    }

                    val grounded = tryGroundingClick(searchTarget, tree)
                    if (grounded != null) {
                        usedGrounding = true
                        matchedSummary = grounded
                        val updatedTree = deviceExecutor.currentUiTree()
                        val inputMatch = nodeMatcher.findBestMatch(updatedTree, searchTarget, ActionType.INPUT_TEXT)
                        if (inputMatch != null && deviceExecutor.setText(inputMatch.node, queryText)) {
                            return StepExecutionRecord(
                                stepId = step.id,
                                type = step.type,
                                description = step.description,
                                status = StepStatus.SUCCEEDED,
                                attempts = attempts,
                                message = "Grounded search icon and searched '$queryText'",
                                matchedNodeSummary = matchedSummary,
                                usedVisionGrounding = true,
                                durationMs = System.currentTimeMillis() - startMs
                            )
                        }
                    }
                    lastMessage = "Could not locate search bar for '$searchTarget'"
                }

                ActionType.CLICK_ELEMENT -> {
                    val tree = deviceExecutor.currentUiTree()
                    val target = step.targetQuery.orEmpty()
                    val match = nodeMatcher.findBestMatch(tree, target, ActionType.CLICK_ELEMENT)
                    if (match != null) {
                        matchedSummary = "${match.source}: ${match.node.nodeId}"
                        if (deviceExecutor.clickNode(match.node)) {
                            return StepExecutionRecord(
                                stepId = step.id,
                                type = step.type,
                                description = step.description,
                                status = StepStatus.SUCCEEDED,
                                attempts = attempts,
                                message = "Clicked '${match.node.primaryLabel.ifBlank { target }}' (${match.source})",
                                matchedNodeSummary = matchedSummary,
                                durationMs = System.currentTimeMillis() - startMs
                            )
                        }
                    }

                    val grounded = tryGroundingClick(target, tree)
                    if (grounded != null) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Grounded and clicked unlabeled element '$target'",
                            matchedNodeSummary = grounded,
                            usedVisionGrounding = true,
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }

                    if (step.allowScrollRecovery && attempts < maxAttempts) {
                        deviceExecutor.scrollForward()
                    }
                    lastMessage = "Target element '$target' not found on current screen (${tree.packageName})"
                }

                ActionType.INPUT_TEXT -> {
                    val tree = deviceExecutor.currentUiTree()
                    val target = step.targetQuery ?: "Input"
                    val value = step.inputText.orEmpty()
                    val match = nodeMatcher.findBestMatch(tree, target, ActionType.INPUT_TEXT)
                    if (match != null && deviceExecutor.setText(match.node, value)) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Entered text into '${match.node.nodeId}'",
                            matchedNodeSummary = "${match.source}: ${match.node.nodeId}",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = "Editable field '$target' not found"
                }

                ActionType.SCROLL_FORWARD -> {
                    if (deviceExecutor.scrollForward()) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Scrolled forward",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = "Unable to scroll forward"
                }

                ActionType.SCROLL_BACKWARD -> {
                    if (deviceExecutor.scrollBackward()) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Scrolled backward",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = "Unable to scroll backward"
                }

                ActionType.NAVIGATE_BACK -> {
                    if (deviceExecutor.navigateBack()) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Navigated back",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = "Back navigation failed"
                }

                ActionType.NAVIGATE_HOME -> {
                    if (deviceExecutor.navigateHome()) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Navigated to home screen",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = "Home navigation failed"
                }

                ActionType.WAIT_FOR_IDLE -> {
                    deviceExecutor.waitMs(stepDelayMs)
                    return StepExecutionRecord(
                        stepId = step.id,
                        type = step.type,
                        description = step.description,
                        status = StepStatus.SUCCEEDED,
                        attempts = attempts,
                        message = "Waited for UI idle",
                        durationMs = System.currentTimeMillis() - startMs
                    )
                }

                ActionType.VERIFY_STATE -> {
                    val tree = deviceExecutor.currentUiTree()
                    val pkgOk = step.expectedPackage == null || tree.packageName == step.expectedPackage
                    val textOk = step.expectedText == null || treeContainsText(tree, step.expectedText)
                    if (pkgOk && textOk) {
                        return StepExecutionRecord(
                            stepId = step.id,
                            type = step.type,
                            description = step.description,
                            status = StepStatus.SUCCEEDED,
                            attempts = attempts,
                            message = "Verified state (pkg=${tree.packageName}, text='${step.expectedText ?: "*"}')",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    }
                    lastMessage = "State verification pending/failed (pkg=${tree.packageName}, expected='${step.expectedText}')"
                }
            }

            if (attempts < maxAttempts && stepDelayMs > 0L) {
                deviceExecutor.waitMs(stepDelayMs)
            }
        }

        return failedRecord(step, attempts, lastMessage, startMs, matchedSummary, usedGrounding)
    }

    private suspend fun tryGroundingClick(query: String, tree: UiTree): String? {
        val candidates = screenGrounder.groundElement(query, tree)
        val best = candidates.firstOrNull { it.confidence >= 0.60 } ?: return null
        val clicked = deviceExecutor.clickCoordinates(best.bounds)
        return if (clicked) "VISION_GROUNDING: ${best.visualHint} (${best.confidence})" else null
    }

    private suspend fun verifyPackageIfNeeded(expectedPackage: String): Boolean {
        val tree = deviceExecutor.currentUiTree()
        return tree.packageName == expectedPackage
    }

    private fun treeContainsText(tree: UiTree, expected: String): Boolean {
        val needle = expected.lowercase()
        return tree.flatten().any { node ->
            node.isVisibleToUser && (
                node.text.orEmpty().lowercase().contains(needle) ||
                    node.contentDescription.orEmpty().lowercase().contains(needle)
                )
        }
    }

    private fun failedRecord(
        step: ActionStep,
        attempts: Int,
        message: String,
        startMs: Long,
        matchedSummary: String? = null,
        usedGrounding: Boolean = false
    ) = StepExecutionRecord(
        stepId = step.id,
        type = step.type,
        description = step.description,
        status = StepStatus.FAILED,
        attempts = attempts,
        message = message,
        matchedNodeSummary = matchedSummary,
        usedVisionGrounding = usedGrounding,
        durationMs = System.currentTimeMillis() - startMs
    )
}
