# D_N_TASKS (Locked) — Demo & Testing Guide

## 1. Running the Deterministic Simulation (No Android Hardware Required)

You can demonstrate and verify the entire 4-stage pipeline locally via `:agent-core`:

### Run Unit Tests
```bash
./gradlew :agent-core:test :app:testDebugUnitTest
```
Covered test suites in `agent-core/src/test/kotlin/com/dntasks/agent/`:
- `ActionPlannerTest`: verifies multi-step decomposition of `"Unlock my phone, search for Notion on the Play Store, install it, and open my notes"` and WhatsApp messaging chains.
- `SafetyGuardrailsTest`: verifies `HIGH` risk confirmation gating on payments, uninstalls, and permission changes.
- `NodeMatcherAndGroundingTest`: verifies clickable-ancestor promotion, editable hint matching, spatial heuristic grounding, and custom `OnDeviceVlmDelegate` invocation.
- `VoiceUnlockCoordinatorTest`: verifies speaker matching, replay-attack rejection, pocket suppression, and Keyguard credential fallback.
- `ContextMonitorTest`: verifies `DRIVING`, `WALKING`, and `SUPPRESSED_IN_POCKET` mode transitions.
- `AgentExecutionLoopTest`: runs full end-to-end execution against `SimulatedDeviceExecutor` including scroll-to-reveal `"Install"` recovery and confirmation approve/deny branches.

### Run the Interactive CLI Simulation
```bash
./gradlew :agent-core:run
```
This runs `DemoSimulationRunnerKt` across three scenarios:
1. Locked phone -> Voiceprint unlock -> Play Store search -> Scroll recovery -> Install Notion -> Open Notes.
2. Driving context -> Open WhatsApp -> Compose message -> Voice confirmation gate.
3. Replay spoof attack -> Immediate rejection before Keyguard dismissal.

---

## 2. Running on a Physical Android Device or Emulator

### Prerequisites
- Android Studio Ladybug / Meerkat (or Android SDK Platform 35 + JDK 17+)
- Android device or emulator running **Android 8.0+ (API 26+)**; **Android 11+ (API 30+)** recommended for `AccessibilityService.takeScreenshot` local grounding.

### Device Permissions & Setup Steps
1. **Install the APK**:
   ```bash
   ./gradlew :app:installDebug
   ```
2. **Grant Microphone Permission**:
   - Tap **Speak** in the app (or grant `RECORD_AUDIO` in Android App Settings) to enable voice command capture and `LockedAgentOrchestratorService`.
3. **Enable Accessibility Service** (required for **Live Device Mode**, optional for **Simulation Mode**):
   - Toggle off **Simulation Mode** in the app and tap **Enable Accessibility Service**, or go to:
     `Settings -> Accessibility -> Installed apps -> D_N_TASKS (Locked) UI Agent -> Turn On`.
   - On Android 13+, if the Accessibility toggle is greyed out for sideloaded APKs, open `Settings -> Apps -> D_N_TASKS (Locked) -> ⋮ (top right) -> Allow restricted settings` first.
4. **Lock-Screen Testing Notes**:
   - Standard Android enforces strong PIN/fingerprint verification on secure lock screens (`KeyguardManager.isDeviceSecure`).
   - For hands-free voice unlock demos on a secure device, enable Android **Extend Unlock / Smart Lock** or test with Swipe-only lock screen; otherwise `AndroidKeyguardController` automatically triggers the safe OS credential fallback prompt.

### Live Pitch Demo Script (iQOO Builders Cup)
1. Open **D_N_TASKS (Locked)** on the device (or emulator) with **Simulation Mode** enabled first to walk judges through the live step trace, `Phone: Locked` transition, and `Safety Confirmation Gate` dialog.
2. Switch **Simulation Mode** off with Accessibility Service enabled and tap **Run Locked Agent** on a Play Store / app launch prompt to show real cross-app UI traversal.
3. Toggle **Driving Mode** or **Spoof Audio** chips to demonstrate `ContextMonitor` audio-first adaptation and anti-spoofing defense.
