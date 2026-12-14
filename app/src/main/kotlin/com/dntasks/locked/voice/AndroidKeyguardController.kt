package com.dntasks.locked.voice

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import com.dntasks.agent.model.VoiceAuthResult
import com.dntasks.agent.voice.KeyguardUnlockBridge
import java.lang.ref.WeakReference

/**
 * Bridges [KeyguardUnlockBridge] to Android's [KeyguardManager] and [PowerManager].
 * Note: Android security policy restricts silent programmatic keyguard dismissal without
 * a TrustAgent or unlocked/Smart-Lock state; when restricted, [requestCredentialFallback]
 * safely prompts the user for PIN/biometric confirmation.
 */
class AndroidKeyguardController(
    private val appContext: Context
) : KeyguardUnlockBridge {

    private var activityRef: WeakReference<Activity>? = null
    var onCredentialFallbackPrompt: (() -> Unit)? = null

    fun attachActivity(activity: Activity?) {
        activityRef = activity?.let { WeakReference(it) }
    }

    override fun isDeviceLocked(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km?.isKeyguardLocked ?: false
    }

    override fun dismissKeyguardWithTrust(authResult: VoiceAuthResult): Boolean {
        if (!authResult.isAuthenticated) return false
        wakeScreenBriefly()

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
    private fun wakeScreenBriefly() {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        if (!pm.isInteractive) {
            val wakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "dntasks:VoiceWakeLock"
            )
            wakeLock.acquire(5_000L)
            if (wakeLock.isHeld) wakeLock.release()
        }
    }
}
