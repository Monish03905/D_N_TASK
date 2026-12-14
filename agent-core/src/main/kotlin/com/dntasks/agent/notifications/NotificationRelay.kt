package com.dntasks.agent.notifications

data class IncomingNotification(
    val id: String,
    val appName: String,
    val packageName: String,
    val sender: String,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val supportsInlineReply: Boolean = true
)

interface NotificationReplyBridge {
    suspend fun sendReply(notificationId: String, replyText: String): Boolean
}

/**
 * Maintains recent messaging notifications and produces hands-free spoken summaries
 * plus confirmed inline replies via [NotificationReplyBridge].
 */
class NotificationRelay(
    private val replyBridge: NotificationReplyBridge? = null
) {
    private val queue = ArrayDeque<IncomingNotification>()

    @Synchronized
    fun push(notification: IncomingNotification) {
        queue.removeAll { it.id == notification.id }
        queue.addFirst(notification)
        while (queue.size > 20) {
            queue.removeLast()
        }
    }

    @Synchronized
    fun latest(): IncomingNotification? = queue.firstOrNull()

    @Synchronized
    fun unread(): List<IncomingNotification> = queue.toList()

    @Synchronized
    fun clear() {
        queue.clear()
    }

    fun buildSpokenBriefing(limit: Int = 3): String {
        val items = unread().take(limit)
        if (items.isEmpty()) {
            return "You have no unread notifications."
        }
        return items.mapIndexed { idx, item ->
            "Message ${idx + 1} from ${item.sender} on ${item.appName}: ${item.message}."
        }.joinToString(" ")
    }

    suspend fun dispatchReply(replyText: String, notificationId: String? = null): Result<IncomingNotification> {
        val target = if (notificationId != null) {
            unread().firstOrNull { it.id == notificationId }
        } else {
            latest()
        } ?: return Result.failure(IllegalStateException("No active notification to reply to."))

        if (!target.supportsInlineReply) {
            return Result.failure(IllegalStateException("Notification from ${target.appName} does not support inline reply."))
        }

        val bridge = replyBridge
            ?: return Result.failure(IllegalStateException("Notification reply bridge is not connected."))

        val sent = bridge.sendReply(target.id, replyText)
        return if (sent) {
            Result.success(target)
        } else {
            Result.failure(IllegalStateException("Android RemoteInput failed to send reply to ${target.sender}."))
        }
    }
}
