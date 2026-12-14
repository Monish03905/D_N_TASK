# D_N_TASKS (Locked) — System Architecture

**Team:** Monish’s Team (Team Code: `CO390U`)  
**Competition:** iQOO Builders Cup — Productivity Track  

## 1. Closed-Loop 4-Stage Pipeline

D_N_TASKS (Locked) eliminates rigid third-party App Action APIs by pairing on-device voice biometric unlock with live Android Accessibility tree perception and gesture dispatch.

```mermaid
flowchart LR
    A["1. Wake & Voice Auth<br/>PhraseWakeWordDetector + AcousticVoiceprintVerifier"] --> B["2. Multi-Step Planner<br/>NaturalLanguageIntentParser + ActionPlanner"]
    B --> C["3. Safety & Context Gate<br/>SafetyGuardrails + ContextMonitor"]
    C --> D["4. UI Perception & Grounding<br/>NodeMatcher + HybridLocalScreenGrounder"]
    D --> E["5. Action Executor<br/>AndroidGestureExecutor / SimulatedDeviceExecutor"]
    E -->|Post-action verification| D
```

## 2. Module Boundaries

### `:agent-core` (Pure Kotlin JVM Library)
- **`com.dntasks.agent.voice`**:
  - `WakeWordEngine` / `PhraseWakeWordDetector`: detects wake phrases (`"Hey Locked"`, `"Ok Locked"`) and suppresses triggers when `ContextSnapshot.isInPocket` is true.
  - `SpeakerVerifier` / `AcousticVoiceprintVerifier`: computes L2 cosine similarity against the owner's enrolled `VoiceprintProfile`, enforcing SNR quality checks and anti-spoofing liveness/replay gates.
  - `VoiceUnlockCoordinator`: coordinates pocket check, speaker verification, and `KeyguardUnlockBridge` dismissal with fallback to OS credential unlock.
- **`com.dntasks.agent.planner`**:
  - `NaturalLanguageIntentParser`: decomposes multi-clause utterances into typed `ParsedIntent` sequences while extracting app names, search queries, recipients, and message bodies.
  - `ActionPlanner`: converts intents into ordered, verifiable `ActionStep` primitives (`UNLOCK_DEVICE`, `OPEN_APP`, `SEARCH_UI`, `CLICK_ELEMENT`, `INPUT_TEXT`, `VERIFY_STATE`, etc.).
  - `SafetyGuardrails`: flags high-risk actions (payments, uninstalls, outgoing messages, permission changes) for explicit human/voice confirmation.
- **`com.dntasks.agent.perception`**:
  - `UiTreeParser`: filters actionable nodes and redacts sensitive fields (password/PIN IDs) from diagnostics.
  - `NodeMatcher`: ranks nodes by exact text, content description, resource ID, hint text, and token overlap, automatically promoting clicks from non-clickable child `TextView`s to clickable parent containers.
  - `HybridLocalScreenGrounder` + `OnDeviceVlmDelegate`: local-only fallback for unlabeled custom UI icons using on-device VLM coordinates (when available) or spatial geometry heuristics.
- **`com.dntasks.agent.context`**:
  - `AdaptiveContextMonitor`: classifies `MotionState` (`STATIONARY`, `WALKING`, `DRIVING`) and pocket state from accelerometer, gyroscope, proximity, and screen telemetry to select `FeedbackMode`.
- **`com.dntasks.agent.executor` & `com.dntasks.agent.simulation`**:
  - `AgentExecutionLoop`: orchestrates step execution, confirmation gates, retry + `SCROLL_FORWARD` recovery, and post-action state assertions.
  - `SimulatedDeviceExecutor` & `SimulatedUiScenarios`: deterministic mock Android environment for local CLI demos and JUnit 5 tests.

### `:app` (Android Kotlin Application)
- **`LockedAccessibilityService`**: maintains the live window root (`rootInActiveWindow`) and dispatches global actions and touch/swipe `GestureDescription`s via `AndroidGestureExecutor`.
- **`AndroidScreenGroundingBridge`**: captures in-memory screenshots via `AccessibilityService.takeScreenshot` (API 30+) without writing pixels to disk or sending data off-device.
- **`AndroidKeyguardController`**: wakes the screen via `PowerManager` and bridges `KeyguardManager.requestDismissKeyguard` with safe credential fallback when Android secure lock policy restricts silent dismissal.
- **`AndroidSensorContextMonitor`**: streams `TYPE_LINEAR_ACCELERATION` (or `TYPE_ACCELEROMETER`), `TYPE_GYROSCOPE`, and `TYPE_PROXIMITY` into `AdaptiveContextMonitor`.
- **`LockedAgentOrchestratorService` & `MainActivity`**: foreground microphone service and Jetpack Compose dashboard supporting both **Simulation Mode** and **Live Device Mode**.

## 3. Security & On-Device Privacy Model
1. **Zero Cloud Screen Uploads**: `UiTreeParser` and `AndroidScreenGroundingBridge` process Accessibility hierarchies and pixel buffers strictly in-memory on device.
2. **Anti-Spoofing Voice Gate**: `AcousticVoiceprintVerifier` rejects low-liveness or replay-flagged samples even when cosine similarity is high.
3. **Mandatory Confirmation Gates**: `SafetyGuardrails` pauses execution and awaits explicit user approval (`ConfirmationHandler`) before payments, uninstalls, message sends, or permission changes.
4. **Keyguard OS Compliance**: On devices secured with strong PIN/biometrics, `AndroidKeyguardController` safely hands off to `requestCredentialFallback()` rather than attempting unsupported lock bypasses.
