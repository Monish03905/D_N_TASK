package com.dntasks.locked.emergency

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.telephony.SmsManager
import com.dntasks.agent.emergency.EmergencyDispatcher
import com.dntasks.agent.emergency.EmergencyLocation

/**
 * Dispatches offline speakerphone emergency calls and location SMS alerts on Android,
 * degrading gracefully to [Intent.ACTION_DIAL] when `CALL_PHONE` is not granted.
 */
class AndroidEmergencyHandler(
    private val appContext: Context
) : EmergencyDispatcher {

    override suspend fun placeSpeakerphoneCall(phoneNumber: String, enableSpeakerphone: Boolean): Boolean {
        if (enableSpeakerphone) {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager?.isSpeakerphoneOn = true
        }

        val hasCallPermission = appContext.checkSelfPermission(Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$phoneNumber")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override suspend fun sendLocationSms(recipientPhone: String, body: String): Boolean {
        val hasSmsPermission = appContext.checkSelfPermission(Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasSmsPermission) return false

        return runCatching {
            val smsManager = appContext.getSystemService(SmsManager::class.java)
            smsManager?.sendTextMessage(recipientPhone, null, body, null, null)
            smsManager != null
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    override suspend fun lastKnownLocation(): EmergencyLocation? {
        val fine = appContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = appContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null

        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            if (loc != null) {
                return EmergencyLocation(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    label = provider.uppercase()
                )
            }
        }
        return null
    }
}
