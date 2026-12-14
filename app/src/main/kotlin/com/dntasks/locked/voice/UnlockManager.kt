package com.dntasks.locked.voice

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.UnlockOutcome
import com.dntasks.agent.model.VoiceAuthResult
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceUnlockDecision
import com.dntasks.agent.voice.KeyguardUnlockBridge
import com.dntasks.agent.voice.VoiceBiometricVerifier
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import java.lang.ref.WeakReference

/**
 * Coordinates screen wake (`PowerManager`), voice biometric verification with confidence scoring,
 * Extend Unlock / Smart Lock dismissal (`KeyguardManager.requestDismissKeyguard`), and
 * safe OS credential fallback when secure lock policy prohibits silent dismissal.
 */
class UnlockManager(
    private val appContext: Context,
    private val verifier: VoiceBiometricVerifier
) : KeyguardUnlockBridge {

    private var activityRef: WeakReference<Activity>? = null
    private val coordinator = VoiceUnlockCoordinator(verifier, this)
    var onCredentialFallbackPrompt: (() -> Unit)? = null

    fun attachActivity(activity: Activity?) {
        activityRef = activity?.let { WeakReference(it) }
    }

    fun verifyAndUnlock(sample: VoiceSample, context: ContextSnapshot): VoiceUnlockDecision {
        return coordinator.unlockIfNeeded(sample, context)
    }

    fun isExtendUnlockEligible(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return !km.isDeviceSecure || !km.isKeyguardLocked
    }

    override fun isDeviceLocked(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km?.isKeyguardLocked ?: false
    }

    override fun dismissKeyguardWithTrust(authResult: VoiceAuthResult): Boolean {
        if (!authResult.isAuthenticated) return false
        wakeScreen()

        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        if (!km.isKeyguardLocked) return true

        val hostActivity = activityRef?.get()
        return if (hostActivity != null && !km.isDeviceSecure) {
            km.requestDismissKeyguard(hostActivity, null)
            true
        } else {
            false
        }
    }

    override fun requestCredentialFallback(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val hostActivity = activityRef?.get()
        if (km != null && hostActivity != null) {
            km.requestDismissKeyguard(hostActivity, null)
            onCredentialFallbackPrompt?.invoke()
            return true
        }
        onCredentialFallbackPrompt?.invoke()
        return false
    }

    @Suppress("DEPRECATION")
    fun wakeScreen() {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        if (!pm.isInteractive) {
            val wakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "dntasks:UnlockManagerWakeLock"
            )
            wakeLock.acquire(5_000L)
            if (wakeLock.isHeld) wakeLock.release()
        }
    }
}
