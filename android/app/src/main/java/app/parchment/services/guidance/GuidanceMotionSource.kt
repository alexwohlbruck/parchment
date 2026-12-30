package app.parchment.services.guidance

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import app.parchment.lib.guidance.MotionSample
import app.parchment.lib.guidance.Vec3

// The devicemotion half of the web's position-source.ts: accelerometer with gravity, gyro in deg/s, and the barometer.

private const val FOREGROUND_PERIOD_US = 20_000

/** 25 Hz: stillness detection needs 10 samples in 1.5 s, which SENSOR_DELAY_NORMAL's 5 Hz never gives. */
private const val BACKGROUND_PERIOD_US = 40_000

/** Lets the sensor hub batch samples for up to this long in the background, waking the processor less often. */
private const val BACKGROUND_LATENCY_US = 1_000_000
private const val PRESSURE_PERIOD_US = 200_000

class GuidanceMotionSource(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private var rotation = Vec3(0.0, 0.0, 0.0)
    private var pressure: Double? = null
    private var linear: Vec3? = null
    private var linearAt = 0L
    private var rotationAt = 0L
    private var period: Int? = null
    private var driving = false

    /** Epoch ms minus elapsed-realtime ms, to put sensor timestamps on the wall clock. */
    private var epochOffsetMs = 0.0

    var onMotion: ((MotionSample) -> Unit)? = null

    /** [background] samples at the rate still detection needs rather than what the drawn facing needs. */
    fun start(background: Boolean, driving: Boolean) {
        val wanted = if (background) BACKGROUND_PERIOD_US else FOREGROUND_PERIOD_US
        if (period == wanted && this.driving == driving) return
        stop()
        this.driving = driving
        period = wanted
        epochOffsetMs = System.currentTimeMillis() - SystemClock.elapsedRealtimeNanos() / 1e6
        val latency = if (background) BACKGROUND_LATENCY_US else 0
        listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE).forEach { type ->
            sensors?.getDefaultSensor(type)?.let { sensors.registerListener(this, it, wanted, latency) }
        }
        if (driving) sensors?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let {
            sensors.registerListener(this, it, wanted, latency)
        }
        sensors?.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sensors.registerListener(this, it, PRESSURE_PERIOD_US, latency) }
    }

    fun stop() {
        sensors?.unregisterListener(this)
        period = null
        linear = null
        rotationAt = 0L
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                rotationAt = event.timestamp
                rotation = Vec3(Math.toDegrees(v[0].toDouble()), Math.toDegrees(v[1].toDouble()), Math.toDegrees(v[2].toDouble()))
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                linearAt = event.timestamp
                linear = Vec3(v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
            }
            Sensor.TYPE_PRESSURE -> pressure = v[0].toDouble()
            Sensor.TYPE_ACCELEROMETER -> onMotion?.invoke(
                MotionSample(
                    (event.timestamp / 1e6 + epochOffsetMs) / 1000.0,
                    Vec3(v[0].toDouble(), v[1].toDouble(), v[2].toDouble()),
                    if (event.timestamp - rotationAt in 0L..120_000_000L) rotation else Vec3(0.0, 0.0, 0.0),
                    pressure,
                    linear.takeIf { event.timestamp - linearAt in 0L..120_000_000L },
                ),
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
