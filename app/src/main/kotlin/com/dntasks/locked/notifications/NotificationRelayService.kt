package com.dntasks.locked.notifications

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.dntasks.agent.notifications.IncomingNotification
import com.dntasks.agent.notifications.NotificationReplyBridge
import com.dntasks.locked.LockedApplication
import java.util.concurrent.ConcurrentHashMap

/**
 * Listens for incoming Android notifications, extracts sender/message text into
 * [LockedApplication.notificationRelay], and dispatches confirmed inline replies
 * via Android's [RemoteInput] actions without touching the screen.
 */
class NotificationRelayService : NotificationListenerService(), NotificationReplyBridge {

    private data class ReplyActionHandle(
        val actionIntent: android.app.PendingIntent,
        val remoteInputs: Array<RemoteInput>
    )

    private val replyHandles = ConcurrentHashMap<String, ReplyActionHandle>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        val extras = sbn.notification.extras
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (sender.isBlank() || body.isBlank()) return

        val replyAction = sbn.notification.actions?.firstOrNull { action ->
            action.remoteInputs?.isNotEmpty() == true && action.actionIntent != null
        }

        val notificationId = sbn.key
        if (replyAction != null && replyAction.remoteInputs != null) {
            replyHandles[notificationId] = ReplyActionHandle(
                actionIntent = replyAction.actionIntent,
                remoteInputs = replyAction.remoteInputs
            )
        }

        val app = application as? LockedApplication ?: return
        app.notificationRelay.push(
            IncomingNotification(
                id = notificationId,
                appName = resolveFriendlyAppName(sbn.packageName),
                packageName = sbn.packageName,
                sender = sender,
                message = body,
                timestampMs = sbn.postTime,
                supportsInlineReply = replyAction != null
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) {
            replyHandles.remove(sbn.key)
        }
    }

    override suspend fun sendReply(notificationId: String, replyText: String): Boolean {
        val handle = replyHandles[notificationId] ?: return false
        val replyIntent = Intent()
        val bundle = Bundle()
        for (input in handle.remoteInputs) {
            bundle.putCharSequence(input.resultKey, replyText)
        }
        RemoteInput.addResultsToIntent(handle.remoteInputs, replyIntent, bundle)
        return runCatching {
            handle.actionIntent.send(this, 0, replyIntent)
            true
        }.getOrDefault(false)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    private fun resolveFriendlyAppName(pkg: String): String = when (pkg) {
        "com.whatsapp" -> "WhatsApp"
        "com.google.android.apps.messaging" -> "Messages"
        "com.google.android.gm" -> "Gmail"
        else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }

    companion object {
        @Volatile
        var activeInstance: NotificationRelayService? = null
            private set
    }
}
