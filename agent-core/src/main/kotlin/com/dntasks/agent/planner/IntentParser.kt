package com.dntasks.agent.planner

import com.dntasks.agent.emergency.EmergencyHandler

sealed interface ParsedIntent {
    data object UnlockDevice : ParsedIntent
    data class OpenApp(val appName: String, val packageName: String) : ParsedIntent
    data class SearchUi(val query: String) : ParsedIntent
    data class ClickElement(val targetLabel: String, val isHighRiskAction: Boolean = false) : ParsedIntent
    data class ClickGridIndex(val gridIndex: Int) : ParsedIntent
    data class InputText(val text: String, val fieldHint: String? = null) : ParsedIntent
    data class SendMessage(val recipient: String, val messageBody: String, val appName: String? = null) : ParsedIntent
    data class UninstallApp(val appName: String) : ParsedIntent
    data class PaymentAction(val summary: String) : ParsedIntent
    data class PermissionChange(val summary: String) : ParsedIntent
    data object ScrollForward : ParsedIntent
    data object ScrollBackward : ParsedIntent
    data object NavigateBack : ParsedIntent
    data object NavigateHome : ParsedIntent
    data object SummarizeScreen : ParsedIntent
    data object ReadNotifications : ParsedIntent
    data class ReplyNotification(val replyText: String) : ParsedIntent
    data object TriggerEmergencySos : ParsedIntent
    data class VerifyTextVisible(val expectedText: String) : ParsedIntent
}

data class ParsedCommandResult(
    val normalizedUtterance: String,
    val intents: List<ParsedIntent>,
    val extractedParams: Map<String, String>
)

/**
 * Deterministic multi-step natural language intent parser that decomposes chained
 * speech instructions into ordered [ParsedIntent] primitives and extracts parameters.
 */
class NaturalLanguageIntentParser(
    private val appRegistry: Map<String, String> = DEFAULT_APP_PACKAGES
) {

    fun parse(utterance: String): ParsedCommandResult {
        val cleaned = utterance.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isBlank()) {
            return ParsedCommandResult(cleaned, emptyList(), emptyMap())
        }

        val params = linkedMapOf<String, String>()
        val intents = mutableListOf<ParsedIntent>()
        var lastTargetApp: String? = null
        var lastSearchedSubject: String? = null

        val clauses = splitIntoClauses(cleaned)
        for (rawClause in clauses) {
            val clause = rawClause.trim()
            if (clause.isEmpty()) continue
            val lower = clause.lowercase()

            when {
                isEmergencyClause(lower) -> {
                    params["emergency_sos"] = "true"
                    intents += ParsedIntent.TriggerEmergencySos
                }

                isSummarizeScreenClause(lower) -> {
                    intents += ParsedIntent.SummarizeScreen
                }

                isReadNotificationsClause(lower) -> {
                    intents += ParsedIntent.ReadNotifications
                }

                isReplyNotificationClause(lower) -> {
                    val replyText = extractNotificationReply(clause)
                    if (replyText.isNotBlank()) {
                        params["notification_reply"] = replyText
                        intents += ParsedIntent.ReplyNotification(replyText)
                    }
                }

                isUnlockClause(lower) -> {
                    intents += ParsedIntent.UnlockDevice
                }

                isPaymentClause(lower) -> {
                    params["payment_intent"] = clause
                    intents += ParsedIntent.PaymentAction(clause)
                }

                isUninstallClause(lower) -> {
                    val app = extractAfterKeywords(clause, listOf("uninstall", "delete app", "remove app", "delete", "remove"))
                        .ifBlank { lastSearchedSubject ?: "selected app" }
                    params["uninstall_target"] = app
                    intents += ParsedIntent.UninstallApp(app)
                }

                isPermissionClause(lower) -> {
                    params["permission_change"] = clause
                    intents += ParsedIntent.PermissionChange(clause)
                }

                isSendMessageClause(lower) -> {
                    val parsedMsg = extractMessageClause(clause)
                    if (parsedMsg != null) {
                        val (recipient, body) = parsedMsg
                        params["recipient"] = recipient
                        params["message_body"] = body
                        intents += ParsedIntent.SendMessage(recipient, body, lastTargetApp)
                    } else {
                        intents += ParsedIntent.ClickElement("Send", isHighRiskAction = true)
                    }
                }

                isSearchOnAppClause(lower) -> {
                    val match = Regex(
                        pattern = """(?:search(?:\s+for)?|find|look\s+up)\s+(.+?)\s+(?:on|in)\s+(.+)""",
                        option = RegexOption.IGNORE_CASE
                    ).find(clause)
                    if (match != null) {
                        val query = cleanPhrase(match.groupValues[1])
                        val appName = cleanPhrase(match.groupValues[2])
                        val pkg = resolvePackage(appName)
                        lastTargetApp = appName
                        lastSearchedSubject = query
                        params["target_app"] = appName
                        params["target_package"] = pkg
                        params["search_query"] = query
                        intents += ParsedIntent.OpenApp(appName, pkg)
                        intents += ParsedIntent.SearchUi(query)
                    }
                }

                isInstallClause(lower) -> {
                    val explicitTarget = extractAfterKeywords(clause, listOf("install"))
                    val resolvedTarget = if (explicitTarget.isBlank() || explicitTarget.equals("it", true) || explicitTarget.equals("the app", true)) {
                        lastSearchedSubject ?: "App"
                    } else {
                        explicitTarget
                    }
                    params["install_target"] = resolvedTarget
                    intents += ParsedIntent.ClickElement("Install")
                    intents += ParsedIntent.VerifyTextVisible("Installed")
                }

                isOpenNotesOrAppClause(lower) -> {
                    val rawTarget = extractAfterKeywords(clause, listOf("open", "launch", "start", "go to"))
                    val target = cleanPhrase(rawTarget)
                    if (target.contains("note", ignoreCase = true) &&
                        (lastSearchedSubject?.contains("notion", ignoreCase = true) == true || target.equals("my notes", true))
                    ) {
                        val pkg = resolvePackage("notion")
                        params["followup_app"] = "Notion"
                        intents += ParsedIntent.OpenApp("Notion", pkg)
                        intents += ParsedIntent.VerifyTextVisible("Notes")
                    } else if (target.isNotBlank()) {
                        val pkg = resolvePackage(target)
                        lastTargetApp = target
                        params["target_app"] = target
                        params["target_package"] = pkg
                        intents += ParsedIntent.OpenApp(target, pkg)
                    }
                }

                isSearchOnlyClause(lower) -> {
                    val query = extractAfterKeywords(clause, listOf("search for", "search", "find", "look up"))
                    if (query.isNotBlank()) {
                        lastSearchedSubject = query
                        params["search_query"] = query
                        intents += ParsedIntent.SearchUi(query)
                    }
                }

                isInputTextClause(lower) -> {
                    val text = extractAfterKeywords(clause, listOf("type", "enter", "write", "input"))
                    if (text.isNotBlank()) {
                        params["input_text"] = text
                        intents += ParsedIntent.InputText(text)
                    }
                }

                extractGridIndex(lower) != null -> {
                    val idx = extractGridIndex(lower)!!
                    params["grid_index"] = idx.toString()
                    intents += ParsedIntent.ClickGridIndex(idx)
                }

                isClickClause(lower) -> {
                    val target = extractAfterKeywords(clause, listOf("click on", "click", "tap on", "tap", "press", "select"))
                    if (target.isNotBlank()) {
                        intents += ParsedIntent.ClickElement(target)
                    }
                }

                lower.contains("scroll down") || lower.contains("scroll forward") -> {
                    intents += ParsedIntent.ScrollForward
                }

                lower.contains("scroll up") || lower.contains("scroll back") -> {
                    intents += ParsedIntent.ScrollBackward
                }

                lower == "go back" || lower == "back" -> {
                    intents += ParsedIntent.NavigateBack
                }

                lower == "go home" || lower == "home" -> {
                    intents += ParsedIntent.NavigateHome
                }
            }
        }

        return ParsedCommandResult(
            normalizedUtterance = cleaned,
            intents = intents,
            extractedParams = params
        )
    }

    private fun splitIntoClauses(text: String): List<String> {
        val normalized = text
            .replace(Regex(",\\s*and\\s+then\\s+", RegexOption.IGNORE_CASE), "|")
            .replace(Regex(",\\s*and\\s+", RegexOption.IGNORE_CASE), "|")
            .replace(Regex("\\s+and\\s+then\\s+", RegexOption.IGNORE_CASE), "|")
            .replace(Regex("\\s+then\\s+", RegexOption.IGNORE_CASE), "|")
            .replace(Regex(",\\s*"), "|")
            .replace(Regex("\\s+and\\s+(?=(unlock|open|launch|search|find|install|click|tap|press|select|type|enter|write|send|pay|uninstall|delete|remove|scroll|go|read|summarize|reply)\\b)", RegexOption.IGNORE_CASE), "|")
        return normalized.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun isEmergencyClause(lower: String): Boolean =
        EmergencyHandler.DISTRESS_PHRASES.any { lower.contains(it) }

    private fun isSummarizeScreenClause(lower: String): Boolean =
        lower.contains("summarize screen") ||
            lower.contains("read screen") ||
            lower.contains("read my screen") ||
            lower.contains("what is on my screen") ||
            lower.contains("what's on my screen")

    private fun isReadNotificationsClause(lower: String): Boolean =
        lower.contains("read notification") ||
            lower.contains("read my notification") ||
            lower.contains("read messages") ||
            lower.contains("check notifications")

    private fun isReplyNotificationClause(lower: String): Boolean =
        Regex("""^reply(?:\s+to\s+notification)?\s+(?:saying|with|that)?\s*.+""").containsMatchIn(lower)

    private fun extractNotificationReply(clause: String): String {
        val match = Regex(
            """reply(?:\s+to\s+notification)?\s+(?:saying|with|that)?\s*(.+)""",
            RegexOption.IGNORE_CASE
        ).find(clause)
        return match?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'').orEmpty()
    }

    private fun extractGridIndex(lower: String): Int? {
        val match = Regex("""^(?:tap|click|select|press)\s+(?:number\s+|badge\s+|#)?(\d+)$""").find(lower)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun isUnlockClause(lower: String): Boolean =
        lower.startsWith("unlock") || lower.contains("unlock my phone") || lower.contains("unlock device")

    private fun isPaymentClause(lower: String): Boolean =
        Regex("""\b(pay|transfer|send money|checkout|purchase|buy now)\b""").containsMatchIn(lower)

    private fun isUninstallClause(lower: String): Boolean =
        Regex("""\b(uninstall|delete app|remove app)\b""").containsMatchIn(lower) ||
            Regex("""^(delete|remove)\s+\w+""").containsMatchIn(lower)

    private fun isPermissionClause(lower: String): Boolean =
        Regex("""\b(grant|revoke|allow|disable|enable)\b.*\b(permission|accessibility|location|camera|microphone|admin)\b""")
            .containsMatchIn(lower)

    private fun isSendMessageClause(lower: String): Boolean =
        Regex("""\b(send|reply|text|message|email)\b.*\b(to|saying)\b""").containsMatchIn(lower) ||
            lower.startsWith("send a message") ||
            lower.startsWith("send message") ||
            lower.startsWith("send email")

    private fun isSearchOnAppClause(lower: String): Boolean =
        Regex("""(?:search(?:\s+for)?|find|look\s+up)\s+.+?\s+(?:on|in)\s+.+""").containsMatchIn(lower)

    private fun isInstallClause(lower: String): Boolean =
        lower.startsWith("install") || lower.contains("install it")

    private fun isOpenNotesOrAppClause(lower: String): Boolean =
        lower.startsWith("open ") || lower.startsWith("launch ") || lower.startsWith("start ") || lower.startsWith("go to ")

    private fun isSearchOnlyClause(lower: String): Boolean =
        lower.startsWith("search") || lower.startsWith("find ") || lower.startsWith("look up ")

    private fun isInputTextClause(lower: String): Boolean =
        lower.startsWith("type ") || lower.startsWith("enter ") || lower.startsWith("write ") || lower.startsWith("input ")

    private fun isClickClause(lower: String): Boolean =
        lower.startsWith("click") || lower.startsWith("tap") || lower.startsWith("press") || lower.startsWith("select")

    private fun extractMessageClause(clause: String): Pair<String, String>? {
        val pattern = Regex(
            """(?:send(?:\s+an?)?\s+(?:message|email)\s+to|text|message|email)\s+(.+?)\s+(?:saying|that|:)\s+(.+)""",
            RegexOption.IGNORE_CASE
        )
        val match = pattern.find(clause) ?: return null
        val recipient = cleanPhrase(match.groupValues[1])
        val body = match.groupValues[2].trim().trim('"', '\'')
        return recipient to body
    }

    private fun extractAfterKeywords(clause: String, prefixes: List<String>): String {
        val lower = clause.lowercase()
        for (prefix in prefixes) {
            if (lower.startsWith(prefix)) {
                return cleanPhrase(clause.substring(prefix.length))
            }
        }
        return ""
    }

    private fun cleanPhrase(value: String): String =
        value.trim()
            .removePrefix("the ")
            .removePrefix("a ")
            .trim('"', '\'', '.', ' ')

    fun resolvePackage(appName: String): String {
        val key = appName.lowercase().trim()
        appRegistry[key]?.let { return it }
        appRegistry.entries.firstOrNull { key.contains(it.key) || it.key.contains(key) }?.let { return it.value }
        val sanitized = key.replace(Regex("[^a-z0-9]"), "")
        return "com.app.$sanitized"
    }

    companion object {
        val DEFAULT_APP_PACKAGES: Map<String, String> = mapOf(
            "play store" to "com.android.vending",
            "google play" to "com.android.vending",
            "google play store" to "com.android.vending",
            "notion" to "notion.id",
            "whatsapp" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "settings" to "com.android.settings",
            "chrome" to "com.android.chrome",
            "gmail" to "com.android.gm",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "google pay" to "com.google.android.apps.nbu.paisa.user",
            "gpay" to "com.google.android.apps.nbu.paisa.user",
            "notes" to "com.dntasks.notes",
            "messages" to "com.google.android.apps.messaging",
            "camera" to "com.android.camera2"
        )
    }
}
