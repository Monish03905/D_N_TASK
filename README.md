<div align="center">

# D_N_TASKS (Locked)

### **"Voice Assistants Talk. Locked Acts."**

An autonomous, on-device Android productivity agent that verifies your voiceprint, unlocks your phone hands-free, and executes multi-step workflows across any app—without needing pre-built third-party APIs.

[![iQOO Builders Cup](https://img.shields.io/badge/iQOO_Builders_Cup-Productivity_Track-FF6D00?style=for-the-badge)](./D_N_TASKS_iQOO_Builders_Cup.pptx)
[![Team Code](https://img.shields.io/badge/Team_Code-CO390U-38BDF8?style=for-the-badge)](./README.md)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](./agent-core/build.gradle.kts)
[![Android](https://img.shields.io/badge/Android-API_26--35-3DDC84?style=for-the-badge&logo=android&logoColor=white)](./app/build.gradle.kts)
[![Core Tests](https://img.shields.io/badge/agent--core_tests-32%2F32_passing-22C55E?style=for-the-badge)](./agent-core/src/test/kotlin/com/dntasks/agent)

**Team:** Monish’s Team (`CO390U`) • **Team Lead:** Monish Ratan Seelam • **Track:** Productivity AI  
📄 [Pitch Deck (PPTX)](./D_N_TASKS_iQOO_Builders_Cup.pptx) • 📐 [Architecture Deep Dive](./docs/architecture.md) • 🚀 [Demo & Device Setup Guide](./docs/demo-guide.md)

</div>

---

## 1. Problem & Vision

Traditional voice assistants (Siri / Google Assistant) stop at rigid app integrations—forcing users back to manual tapping whenever an app lacks explicit App Actions or a command spans multiple apps.

| Dimension | Legacy Assistants (Siri / Google) | **D_N_TASKS (Locked)** |
| :--- | :--- | :--- |
| **App Coverage** | ❌ **Trapped in Pre-Built APIs** — Fails inside apps without explicit Shortcuts/App Actions | ✅ **Universal UI-Level Control** — Reads live Android Accessibility trees to tap, type, and scroll inside *any* app |
| **Multi-Step Workflows** | ❌ **Single-Step Bottleneck** — Breaks on chained prompts like *"Install Notion, log in, and open notes"* | ✅ **End-to-End Task Chaining** — Decomposes one spoken sentence into verifiable sequential sub-goals |
| **Lock-Screen Friction** | ❌ **Manual Unlock Required** — Demands touch or face alignment before real execution | ✅ **Voiceprint Biometric Unlock** — Verifies owner voice embedding + liveness to dismiss Keyguard hands-free |
| **Hands-Free Safety** | ❌ **Screen-Glance Dependent** — Unsafe while driving, cooking, or for motor-impaired users | ✅ **100% Eyes-Free & Touch-Free** — Sensor-aware voice feedback + confirmation gates before risky actions |

### Four Core Capabilities
1. **01 · Voiceprint Unlock** — On-device speaker verification (`AcousticVoiceprintVerifier`) + anti-spoofing replay gate dismisses the lock screen hands-free.
2. **02 · Zero-API Execution** — Navigates Play Store and arbitrary third-party UIs via `LockedAccessibilityService` and `NodeMatcher`.
3. **03 · Multi-Step Chaining** — `ActionPlanner` & `AgentExecutionLoop` chain actions across app boundaries with retry and scroll recovery.
4. **04 · On-Device Privacy** — Local XML hierarchy parsing, PII redaction, and in-memory screen grounding keep sensitive user data on-phone.

---

## 2. System Architecture — 4-Stage Autonomous Pipeline

<p align="center">
  <img src="./docs/assets/architecture-pipeline.png" alt="D_N_TASKS (Locked) 4-Stage Autonomous Voice-to-UI Architecture" width="100%" />
</p>

### Closed-Loop Perception & Execution Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant Wake as VoiceAuth & Wake<br/>(PhraseWakeWordDetector / Verifier)
    participant Plan as Multi-Step Planner<br/>(ActionPlanner / SafetyGuardrails)
    participant Ctx as ContextMonitor<br/>(Accelerometer / Gyro / Proximity)
    participant UI as UI Perception<br/>(AccessibilityService / NodeMatcher / Grounder)
    participant Exec as Action Executor<br/>(AndroidGestureExecutor / Simulator)

    User->>Wake: "Hey Locked, unlock phone, search Notion on Play Store, install it..."
    Wake->>Ctx: Query pocket & motion state
    Ctx-->>Wake: ContextSnapshot (allowWakeUnlock=true, feedbackMode)
    Wake->>Wake: Verify speaker cosine similarity + liveness check
    Wake->>Exec: Dismiss Keyguard (or safe credential fallback)
    Wake->>Plan: Forward stripped command
    Plan-->>Exec: Ordered ActionStep[] + extracted parameters

    loop For each ActionStep
        Plan->>Plan: Evaluate SafetyGuardrails (LOW / MEDIUM / HIGH)
        opt High-Risk Action (Pay / Uninstall / Send Message / Permissions)
            Plan->>User: Mandatory Voice / UI Confirmation Prompt
            User-->>Plan: "Confirm" (APPROVED) or "Cancel" (DENIED)
        end
        Exec->>UI: Capture live UiTree (PII fields redacted)
        UI->>UI: Rank nodes (text, desc, hint, resId) -> promote clickable parent
        opt Unlabeled Custom Icon
            UI->>UI: HybridLocalScreenGrounder (On-Device VLM / Spatial Heuristic)
        end
        Exec->>Exec: Dispatch Click / SetText / Scroll + Verify post-action state
    end
```

### Stage-by-Stage Breakdown & Codebase Mapping

| Stage | Responsibility | Core Engine (`:agent-core`) | Android Integration (`:app`) |
| :--- | :--- | :--- | :--- |
| **Stage 01**<br/>Wake-Word & Voice Auth | Wake-phrase filtering, speaker embedding verification, anti-spoofing replay gate, Keyguard unlock & safe credential fallback | `PhraseWakeWordDetector`<br/>`AcousticVoiceprintVerifier`<br/>`VoiceBiometricVerifier`<br/>`VoiceUnlockCoordinator` | `AndroidWakeWordHook`<br/>`AndroidSpeechRecognizerBridge`<br/>`UnlockManager`<br/>`PermissionHelper` |
| **Stage 02**<br/>Multi-Step Task Planner | Splits multi-clause speech & single-phrase routines into ordered `ActionStep`s, parameter extraction, failure rollback, `SafetyGate` | `NaturalLanguageIntentParser`<br/>`ActionPlanner`<br/>`RoutineManager`<br/>`SafetyGate` | `LockedAgentOrchestratorService`<br/>`AgentViewModel` |
| **Stage 03**<br/>UI Tree & Screen Parser | Event-driven node traversal, PII redaction, semantic ranking, numbered grid badges (`1..N`), local VLM fallback | `UiTreeParser`<br/>`NodeMatcher`<br/>`GridNumberingEngine`<br/>`ScreenReaderAgent`<br/>`HybridLocalScreenGrounder` | `LockedAccessibilityService`<br/>`AccessibilityNodeExtractor`<br/>`GridOverlayService`<br/>`AndroidScreenGroundingBridge` |
| **Stage 04**<br/>Action Executor & Loop | Dispatches native taps, text input, swipes, scroll recovery, notification read/reply, offline SOS, and state verification | `DeviceActionExecutor`<br/>`AgentExecutionLoop`<br/>`NotificationRelay`<br/>`EmergencyHandler` | `AndroidGestureExecutor`<br/>`NotificationRelayService`<br/>`AndroidEmergencyHandler`<br/>`TtsFeedbackSpeaker` |

---

## 3. Daily-Use & Accessibility Power Features

Beyond chained cross-app automation, D_N_TASKS (Locked) includes six assistive and everyday workflows designed for flagship Android & iQOO hardware:

| Feature | Module / Class | What It Does |
| :--- | :--- | :--- |
| **Onboarding & Permission Wizard** | `PermissionHelper` + Compose Wizard | Checks and guides users step-by-step through Microphone, Accessibility Service, Overlay (`SYSTEM_ALERT_WINDOW`), and Notification Listener permissions. |
| **Screen Summarizer & Reader** | `ScreenReaderAgent` + `TtsFeedbackSpeaker` | Summarizes the active screen's text hierarchy, input fields, and clickable controls (with password/PIN redaction) and reads it aloud via Android `TextToSpeech`. |
| **Custom Voice Macros / Routines** | `RoutineManager` | Expands single-phrase triggers—including built-in *"Driving Mode"*, *"Morning Briefing"*, *"Bedtime Mode"*, and custom user macros—into full multi-step pipelines. |
| **Numbered Grid Overlay Fallback** | `GridNumberingEngine` + `GridOverlayService` | Overlays numbered badges (`1, 2, 3...`) onto clickable screen nodes via `WindowManager` so motor-impaired users can say *"Tap 2"* or *"Click 4"* on unlabeled UIs. |
| **Hands-Free Notification Read & Reply** | `NotificationRelay` + `NotificationRelayService` | Reads incoming messages aloud via `NotificationListenerService` and dispatches confirmed `RemoteInput` replies after `SafetyGate` approval. |
| **Offline Emergency SOS Macro** | `EmergencyHandler` + `AndroidEmergencyHandler` | Detects distress phrases (*"Emergency SOS"*) and triggers speakerphone emergency dialing + GPS location SMS without cloud dependency. |
| **Sensor & Battery Context Engine** | `AdaptiveContextMonitor` + `AndroidSensorContextMonitor` | Combines proximity (pocket guard), accelerometer/gyroscope (driving/walking detection), and `BatteryManager` (`LOW_POWER_DUTY_CYCLE`) to adjust feedback and polling intervals (`250ms`–`3000ms`). |

---

## 4. Live Execution Traces & Safety Guardrails

<p align="center">
  <img src="./docs/assets/execution-trace-flow.png" alt="Live Execution Traces and Safety Guardrails" width="100%" />
</p>

### What Happens During Each Scenario?
1. **Cross-App Play Store Install & Launch (`7/7 steps`)**
   - Utterance: `"Unlock my phone, search for Notion on the Play Store, install it, and open my notes"`
   - Verifies owner voiceprint (`cosineSimilarity = 1.00`), dismisses Keyguard, launches `com.android.vending`, taps the Search bar container (automatically promoting click from the non-clickable `"Search"` label), inputs `"Notion"`, recovers when `"Install"` is initially below the fold via `SCROLL_FORWARD`, taps `"Install"`, verifies `"Installed"`, launches `notion.id`, and verifies `"Notes"`.
2. **Driving Context + Mandatory Confirmation Gate (`5/5 steps`)**
   - Utterance: `"Open WhatsApp and send a message to Priya saying I am running 10 minutes late"`
   - `AdaptiveContextMonitor` detects `DRIVING` and switches to `HANDS_FREE_EYES_FREE` audio prompts.
   - `SafetyGuardrails` pauses *before* tapping `"Send"` (`RiskLevel.HIGH`), requesting voice/UI approval; denying aborts safely (`CONFIRMATION_DENIED`) with zero message sent.
3. **Anti-Spoofing Replay Defense (`REPLAY_ATTACK_BLOCKED`)**
   - Even if an attacker replays a recording with `cosineSimilarity = 1.00`, `AcousticVoiceprintVerifier` blocks unlock immediately when `livenessScore < 0.70` or `isReplaySuspected == true`.

---

## 5. Mobile Hardware Intelligence & On-Device Privacy

| Hardware / AI Pillar | Implementation in D_N_TASKS (Locked) | Behavior & Privacy Guarantee |
| :--- | :--- | :--- |
| **Voice & Biometrics** | `AcousticVoiceprintVerifier` + `VoiceUnlockCoordinator` | Local L2 cosine similarity over speaker embeddings + SNR quality gate + replay/liveness check before `KeyguardManager` dismissal. |
| **Accelerometer & Gyroscope** | `AndroidSensorContextMonitor` → `AdaptiveContextMonitor` | Classifies `STATIONARY` (`VISUAL_AND_CHIME`), `WALKING` (`VOICE_CONCISE`), and `DRIVING` (`HANDS_FREE_EYES_FREE`) to adapt TTS vs. visual feedback. |
| **Proximity & Screen State** | `Sensor.TYPE_PROXIMITY` + `PowerManager.isInteractive` | Detects pocket state (`SUPPRESSED_IN_POCKET`), disabling accidental wake-word unlocks when proximity is near (`< 2.0 cm`) and screen is off. |
| **Battery & Power Duty Cycling** | `BatteryManager` + `PowerManager.isPowerSaveMode` | Switches between `PERFORMANCE` (`250ms`), `BALANCED` (`750ms`), and `LOW_POWER_DUTY_CYCLE` (`3000ms`) polling when battery drops `<= 20%` or Power Saver is active. |
| **Zero-Cloud Screen AI** | `UiTreeParser` + `AndroidScreenGroundingBridge` | Accessibility XML hierarchies and `takeScreenshot` buffers (API 30+) stay strictly in device RAM; sensitive password/PIN fields are redacted before diagnostics; `OnDeviceVlmDelegate` provides a clean hook for local Snapdragon/iQOO NPU models. |

---

## 6. Prototype Roadmap & Real-World Impact

| Phase | Milestone (from Builders Cup Deck) | Current Repository Status |
| :--- | :--- | :--- |
| **Phase 1 — Prototype Round** | Core UI Executor (`AccessibilityService` + `SpeechRecognizer` + tap/type/Play Store flow) | ✅ **Implemented** in `:agent-core` + `:app` (`LockedAccessibilityService`, `AndroidGestureExecutor`, `AndroidSpeechRecognizerBridge`) |
| **Phase 2 — Unlock & Guardrails** | Voiceprint Keyguard unlock + confirmation gates before payments, uninstalls, messages, permissions | ✅ **Implemented** (`AcousticVoiceprintVerifier`, `VoiceUnlockCoordinator`, `AndroidKeyguardController`, `SafetyGuardrails`) |
| **Phase 3 — Zero-Shot Grounding** | Compact on-device Vision-Language UI grounding for custom-rendered apps | ✅ **Bridge & Heuristic Fallback Implemented** (`HybridLocalScreenGrounder`, `AndroidScreenGroundingBridge`, pluggable `OnDeviceVlmDelegate` for NPU VLM weights) |

### Measurable Impact
- **Digital Accessibility:** Enables users with motor impairments to operate third-party Android apps independently by voice.
- **Distraction-Free Safety:** Replaces manual screen glances and taps while driving, cooking, or commuting with audio-first confirmation.
- **10x Workflow Speed:** Collapses 8–10 manual screen taps across lock screen, Play Store, and target apps into one spoken sentence.
- **Built-In Trust:** Combines voice biometrics, anti-spoofing liveness checks, and human confirmation gates.

---

## 7. Repository Architecture

```text
D_N_TASK/
├── D_N_TASKS_iQOO_Builders_Cup.pptx        # Official Round 1 Ideation & Architecture Pitch Deck
├── README.md                               # Project overview, visuals, setup & verification guide
├── settings.gradle.kts                     # Multi-module Gradle build (:agent-core, :app)
├── build.gradle.kts                        # Root plugin declarations
├── gradlew / gradlew.bat                   # Cross-platform Gradle 8.10.2 wrapper scripts
├── gradle/
│   ├── libs.versions.toml                  # Centralized Kotlin / Android / Compose / JUnit catalog
│   └── wrapper/                            # Gradle wrapper jar & properties
├── agent-core/                             # Pure Kotlin JVM agent engine, simulator & tests
│   └── src/
│       ├── main/kotlin/com/dntasks/agent/
│       │   ├── accessibility/              # ScreenReaderAgent
│       │   ├── context/                    # AdaptiveContextMonitor (motion, pocket, battery duty-cycle)
│       │   ├── emergency/                  # EmergencyHandler
│       │   ├── executor/                   # DeviceActionExecutor, AgentExecutionLoop (with rollback)
│       │   ├── model/                      # ActionModels, UiModels, VoiceModels, ContextModels
│       │   ├── notifications/              # NotificationRelay
│       │   ├── perception/                 # UiTreeParser, NodeMatcher, GridNumberingEngine, ScreenGrounding
│       │   ├── planner/                    # IntentParser, ActionPlanner, SafetyGate
│       │   ├── routines/                   # RoutineManager
│       │   ├── simulation/                 # SimulatedUiScenarios, SimulatedDeviceExecutor, DemoSimulationRunner
│       │   └── voice/                      # SpeakerVerifier, AcousticVoiceprintVerifier, WakeWordEngine, VoiceUnlockCoordinator
│       └── test/kotlin/com/dntasks/agent/
│           ├── ActionPlannerTest.kt
│           ├── AgentExecutionLoopTest.kt
│           ├── ContextMonitorTest.kt
│           ├── DailyFeaturesAndAccessibilityTest.kt
│           ├── NodeMatcherAndGroundingTest.kt
│           ├── SafetyGuardrailsTest.kt
│           └── VoiceUnlockCoordinatorTest.kt
├── app/                                    # Native Android Kotlin + Jetpack Compose application
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/xml/accessibility_service_config.xml
│       │   └── kotlin/com/dntasks/locked/
│       │       ├── LockedApplication.kt
│       │       ├── accessibility/          # LockedAccessibilityService (event-driven), AccessibilityNodeExtractor, AndroidGestureExecutor, AndroidScreenGroundingBridge
│       │       ├── emergency/              # AndroidEmergencyHandler
│       │       ├── notifications/          # NotificationRelayService
│       │       ├── onboarding/             # PermissionHelper
│       │       ├── overlay/                # GridOverlayService
│       │       ├── sensors/                # AndroidSensorContextMonitor
│       │       ├── service/                # LockedAgentOrchestratorService
│       │       ├── ui/                     # MainActivity, AgentViewModel, LockedTheme
│       │       └── voice/                  # UnlockManager, AndroidWakeWordHook, AndroidSpeechRecognizerBridge, AndroidKeyguardController, TtsFeedbackSpeaker
│       └── test/kotlin/com/dntasks/locked/
│           └── AndroidNodeMappingTest.kt
└── docs/
    ├── assets/                             # Architecture & execution trace diagrams
    ├── architecture.md                     # Technical module & security specification
    └── demo-guide.md                       # Local simulation & Android device walkthrough
```

---

## 8. Quick Start & Verification

### A. Run Unit Tests & Deterministic Simulation Locally (No Android Device Needed)

Uses the included Gradle wrapper (`./gradlew` on macOS/Linux or `.\gradlew.bat` on Windows) with JDK 17 or JDK 21:

```bash
# Run all core JVM unit tests
./gradlew :agent-core:test

# Run the deterministic 5-scenario CLI demo (Play Store, Driving + SafetyGate, Replay block, Morning Briefing, Grid + SOS)
./gradlew :agent-core:run
```

**Observed Verification Results (`:agent-core`):**
- `ActionPlannerTest`: 5 passed, 0 failed
- `AgentExecutionLoopTest`: 6 passed, 0 failed
- `ContextMonitorTest`: 3 passed, 0 failed
- `DailyFeaturesAndAccessibilityTest`: 7 passed, 0 failed
- `NodeMatcherAndGroundingTest`: 5 passed, 0 failed
- `SafetyGuardrailsTest`: 2 passed, 0 failed
- `VoiceUnlockCoordinatorTest`: 4 passed, 0 failed
- **Total:** **32/32 tests passing**, and **5/5 CLI simulation scenarios** verified.

### B. Build & Run on an Android Device / Emulator
1. Ensure Android SDK Platform **35** (`ANDROID_HOME`) and an **Android 8.0+ (API 26+)** device or emulator are configured (API 30+ recommended for `AccessibilityService.takeScreenshot` local grounding).
2. Install the debug build:
   ```bash
   ./gradlew :app:installDebug
   ```
3. Inside **D_N_TASKS (Locked)**:
   - **Simulation Mode (Default):** Immediately run presets (`Play Store`, `Msg Guardrail`), toggle `Phone: Locked` / `Driving Mode` / `Spoof Audio`, and inspect the live execution trace and confirmation dialog without extra permissions.
   - **Live Device Mode:** Toggle off **Simulation Mode**, grant `RECORD_AUDIO`, and enable **D_N_TASKS (Locked) UI Agent** under **Settings → Accessibility**.

### Hardware Permissions & OS Policy Notes
- **`BIND_ACCESSIBILITY_SERVICE`:** Must be enabled manually by the user. On Android 13+ sideloaded APKs, first enable **Allow restricted settings** in *App Info → ⋮ (top right)*.
- **`RECORD_AUDIO` & `FOREGROUND_SERVICE_MICROPHONE`:** Runtime microphone permission required for live voice capture and `LockedAgentOrchestratorService`.
- **`KeyguardManager` Unlock:** Standard Android prevents third-party apps from silently bypassing a secure PIN/pattern/biometric lock screen without an OS-privileged TrustAgent; `AndroidKeyguardController` wakes the display, supports swipe/Extend-Unlock dismissal, and safely invokes `requestCredentialFallback()` when secured.
