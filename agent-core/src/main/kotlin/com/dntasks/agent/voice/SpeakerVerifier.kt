package com.dntasks.agent.voice

import com.dntasks.agent.model.VoiceAuthResult
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceprintProfile

interface SpeakerVerifier {
    fun enroll(profile: VoiceprintProfile)
    fun hasEnrolledProfile(): Boolean
    fun verify(sample: VoiceSample): VoiceAuthResult
    fun clearProfile()
}

interface KeyguardUnlockBridge {
    fun isDeviceLocked(): Boolean
    fun dismissKeyguardWithTrust(authResult: VoiceAuthResult): Boolean
    fun requestCredentialFallback(): Boolean
}
