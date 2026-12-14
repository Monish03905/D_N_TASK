package com.dntasks.locked.sensors

import android.app.KeyguardManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.SensorTelemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Streams hardware accelerometer, gyroscope, proximity, screen, and keyguard state
 * into [AdaptiveContextMonitor] so the agent adapts feedback mode in real time.
 */
class AndroidSensorContextMonitor(
    private val appContext: Context,
    private val monitor: AdaptiveContextMonitor = AdaptiveContextMonitor()
) : SensorEventListener {

    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val keyguardManager = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    @Volatile
    private var linearAccel = 0.1f

    @Volatile
    private var gyroMagnitude = 0.02f

    @Volatile
    private var proximityCm = 8.0f

    @Volatile
    private var drivingOverride = false

    private val _snapshot = MutableStateFlow(currentSnapshot())
    val snapshot: StateFlow<ContextSnapshot> = _snapshot.asStateFlow()

    fun start() {
        val sm = sensorManager ?: return
        val accelSensor = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyroSensor = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val proximitySensor = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)

        accelSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        gyroSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        proximitySensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        refresh()
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    fun setDrivingHint(enabled: Boolean) {
        drivingOverride = enabled
        refresh()
    }

    fun currentSnapshot(): ContextSnapshot {
        val telemetry = SensorTelemetry(
            linearAccelerationMs2 = linearAccel,
            gyroRotationRadSec = gyroMagnitude,
            proximityNearCm = proximityCm,
            isScreenOn = powerManager?.isInteractive ?: true,
            isDeviceLocked = keyguardManager?.isKeyguardLocked ?: false,
            isInVehicleSpeedHint = drivingOverride
        )
        return monitor.evaluate(telemetry)
    }

    fun refresh() {
        _snapshot.value = currentSnapshot()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        when (event.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                linearAccel = magnitude3(event.values)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                linearAccel = kotlin.math.abs(magnitude3(event.values) - SensorManager.GRAVITY_EARTH)
            }
            Sensor.TYPE_GYROSCOPE -> {
                gyroMagnitude = magnitude3(event.values)
            }
            Sensor.TYPE_PROXIMITY -> {
                proximityCm = event.values.firstOrNull() ?: 8.0f
            }
        }
        refresh()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun magnitude3(values: FloatArray): Float {
        if (values.size < 3) return 0f
        val x = values[0]
        val y = values[1]
        val z = values[2]
        return sqrt(x * x + y * y + z * z)
    }
}
