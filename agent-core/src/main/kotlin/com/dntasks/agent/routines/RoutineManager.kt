package com.dntasks.agent.routines

data class VoiceRoutine(
    val id: String,
    val triggerPhrase: String,
    val description: String,
    val chainedCommands: List<String>,
    val isBuiltIn: Boolean = false
)

/**
 * Stores built-in and user-defined single-phrase voice macros (e.g. "Driving Mode",
 * "Morning Briefing", "Bedtime Mode") that expand into full multi-step command pipelines.
 */
class RoutineManager {

    private val routines = linkedMapOf<String, VoiceRoutine>()

    init {
        registerDefaults()
    }

    fun registerRoutine(routine: VoiceRoutine) {
        val key = normalize(routine.triggerPhrase)
        require(key.isNotEmpty()) { "Routine triggerPhrase cannot be blank." }
        require(routine.chainedCommands.isNotEmpty()) { "Routine must contain at least one command." }
        routines[key] = routine
    }

    fun removeRoutine(triggerPhrase: String): Boolean =
        routines.remove(normalize(triggerPhrase)) != null

    fun listRoutines(): List<VoiceRoutine> = routines.values.toList()

    fun matchRoutine(utterance: String): VoiceRoutine? {
        val norm = normalize(utterance)
        if (norm.isEmpty()) return null
        routines[norm]?.let { return it }
        return routines.entries
            .sortedByDescending { it.key.length }
            .firstOrNull { (trigger, _) ->
                norm == trigger || norm.startsWith("run $trigger") || norm.startsWith("start $trigger") || norm.startsWith("activate $trigger")
            }
            ?.value
    }

    fun expandToCommandString(routine: VoiceRoutine): String =
        routine.chainedCommands.joinToString(", then ")

    private fun registerDefaults() {
        registerRoutine(
            VoiceRoutine(
                id = "routine-driving",
                triggerPhrase = "driving mode",
                description = "Read incoming notifications aloud and open navigation",
                chainedCommands = listOf(
                    "read my notifications",
                    "open Maps",
                    "summarize screen"
                ),
                isBuiltIn = true
            )
        )
        registerRoutine(
            VoiceRoutine(
                id = "routine-morning",
                triggerPhrase = "morning briefing",
                description = "Unlock phone, read notifications, and open Notion notes",
                chainedCommands = listOf(
                    "unlock my phone",
                    "read my notifications",
                    "open Notion",
                    "summarize screen"
                ),
                isBuiltIn = true
            )
        )
        registerRoutine(
            VoiceRoutine(
                id = "routine-bedtime",
                triggerPhrase = "bedtime mode",
                description = "Open Settings, summarize status, and return home",
                chainedCommands = listOf(
                    "open Settings",
                    "summarize screen",
                    "go home"
                ),
                isBuiltIn = true
            )
        )
    }

    private fun normalize(text: String): String =
        text.trim().lowercase().replace(Regex("\\s+"), " ")
}
