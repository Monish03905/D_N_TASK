package com.dntasks.locked.onboarding

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.dntasks.locked.accessibility.LockedAccessibilityService
import com.dntasks.locked.notifications.NotificationRelayService

data class PermissionChecklistState(
    val microphoneGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
    val notificationListenerEnabled: Boolean = false
) {
    val allCorePermissionsReady: Boolean
        get() = microphoneGranted && accessibilityEnabled && overlayGranted && notificationListenerEnabled

    val grantedCount: Int
        get() = listOf(
            microphoneGranted,
            accessibilityEnabled,
            overlayGranted,
            notificationListenerEnabled
        ).count { it }
}

/**
 * Checks onboarding permissions and generates safe system-settings [Intent]s for
 * Microphone, Accessibility Service, Overlay (`SYSTEM_ALERT_WINDOW`), and Notification Listener.
 */
class PermissionHelper(
    private val context: Context
) {

    fun inspect(): PermissionChecklistState {
        return PermissionChecklistState(
            microphoneGranted = hasMicrophonePermission(),
            accessibilityEnabled = isAccessibilityServiceEnabled(),
            overlayGranted = hasOverlayPermission(),
            notificationListenerEnabled = isNotificationListenerEnabled()
        )
    }

    fun hasMicrophonePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun isAccessibilityServiceEnabled(): Boolean {
        if (LockedAccessibilityService.isConnected.value) return true
        val expected = ComponentName(context, LockedAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

    fun isNotificationListenerEnabled(): Boolean {
        val expected = ComponentName(context, NotificationRelayService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun overlaySettingsIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun notificationListenerSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
