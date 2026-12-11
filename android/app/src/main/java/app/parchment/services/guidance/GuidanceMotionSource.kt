package app.parchment.services.guidance

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.parchment.lib.guidance.MotionSample
import app.parchment.lib.guidance.Vec3

// The devicemotion half of the web's position-source.ts: accelerometer with gravity, gyro in deg/s, and the barometer.

class GuidanceMotionSource(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private var rotation = Vec3(0.0, 0.0, 0.0)
    private var pressure: Double? = null
    private var delay: Int? = null

    var onMotion: ((MotionSample) -> Unit)? = null

    /** [background] samples at the rate still detection needs rather than what the drawn facing needs. */
    fun start(background: Boolean = false) {
        val wanted = if (background) SensorManager.SENSOR_DELAY_NORMAL else SensorManager.SENSOR_DELAY_GAME
        if (delay == wanted) return
        stop()
        delay = wanted
        listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE).forEach { type ->
            sensors?.getDefaultSensor(type)?.let { sensors.registerListener(this, it, wanted) }
        }
        sensors?.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() {
        sensors?.unregisterListener(this)
        delay = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> rotation = Vec3(Math.toDegrees(v[0].toDouble()), Math.toDegrees(v[1].toDouble()), Math.toDegrees(v[2].toDouble()))
            Sensor.TYPE_PRESSURE -> pressure = v[0].toDouble()
            Sensor.TYPE_ACCELEROMETER -> onMotion?.invoke(
                MotionSample(System.currentTimeMillis() / 1000.0, Vec3(v[0].toDouble(), v[1].toDouble(), v[2].toDouble()), rotation, pressure),
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
