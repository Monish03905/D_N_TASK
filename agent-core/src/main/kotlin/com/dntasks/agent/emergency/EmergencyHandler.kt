package com.dntasks.agent.emergency

data class EmergencyLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String = "Current GPS Fix"
)

data class EmergencySosConfig(
    val emergencyNumber: String = "112",
    val trustedContactPhone: String = "+919999999999",
    val enableSpeakerphone: Boolean = true
)

data class EmergencySosOutcome(
    val callInitiated: Boolean,
    val speakerphoneEnabled: Boolean,
    val smsSent: Boolean,
    val message: String
)

interface EmergencyDispatcher {
    suspend fun placeSpeakerphoneCall(phoneNumber: String, enableSpeakerphone: Boolean): Boolean
    suspend fun sendLocationSms(recipientPhone: String, body: String): Boolean
    suspend fun lastKnownLocation(): EmergencyLocation?
}

/**
 * Offline Emergency SOS handler that detects distress phrases and dispatches
 * speakerphone emergency calling + location SMS without cloud dependency.
 */
class EmergencyHandler(
    private val config: EmergencySosConfig = EmergencySosConfig(),
    private val dispatcher: EmergencyDispatcher? = null
) {

    fun isDistressPhrase(utterance: String): Boolean {
        val lower = utterance.trim().lowercase()
        return DISTRESS_PHRASES.any { lower.contains(it) }
    }

    suspend fun triggerSos(): EmergencySosOutcome {
        val bridge = dispatcher ?: return EmergencySosOutcome(
            callInitiated = false,
            speakerphoneEnabled = false,
            smsSent = false,
            message = "Emergency dispatcher unavailable."
        )

        val loc = bridge.lastKnownLocation()
        val locText = if (loc != null) {
            "Location: https://maps.google.com/?q=${loc.latitude},${loc.longitude} (${loc.label})"
        } else {
            "Location unavailable (offline SOS)"
        }
        val smsBody = "EMERGENCY SOS from D_N_TASKS (Locked). Need immediate help. $locText"

        val callOk = bridge.placeSpeakerphoneCall(config.emergencyNumber, config.enableSpeakerphone)
        val smsOk = bridge.sendLocationSms(config.trustedContactPhone, smsBody)

        val summary = buildString {
            append("SOS triggered: ")
            append(if (callOk) "calling ${config.emergencyNumber} on speakerphone" else "call failed")
            append(", ")
            append(if (smsOk) "location SMS sent to ${config.trustedContactPhone}" else "SMS failed")
            append(".")
        }
        return EmergencySosOutcome(
            callInitiated = callOk,
            speakerphoneEnabled = callOk && config.enableSpeakerphone,
            smsSent = smsOk,
            message = summary
        )
    }

    companion object {
        val DISTRESS_PHRASES = listOf(
            "emergency sos",
            "help me emergency",
            "trigger sos",
            "call emergency",
            "sos help"
        )
    }
}
