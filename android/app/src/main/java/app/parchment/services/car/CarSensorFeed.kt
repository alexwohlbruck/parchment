package app.parchment.services.car

import androidx.car.app.CarContext
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.CarHardwareLocation
import androidx.car.app.hardware.info.CarSensors
import androidx.car.app.hardware.info.Compass
import androidx.car.app.hardware.info.Speed

/**
 * The car's own speedometer, compass and GNSS where its host shares them, fed to [onSpeed], [onCompass] and
 * [onLocation]. Hosts and carmakers differ; a reading that is missing, unimplemented or refused is simply skipped.
 */
class CarSensorFeed(
    private val carContext: CarContext,
    private val location: CarLocation,
    private val onSpeed: (Double, Double) -> Unit,
) {
    private val hardware by lazy { runCatching { carContext.getCarService(CarHardwareManager::class.java) }.getOrNull() }
    private var stops: List<() -> Unit> = emptyList()

    private val speed = OnCarDataAvailableListener<Speed> { reading ->
        reading.rawSpeedMetersPerSecond.ok()?.let { metres ->
            val at = reading.rawSpeedMetersPerSecond.timestampMillis / 1000.0
            val age = android.os.SystemClock.elapsedRealtime() / 1000.0 - at
            if (age in -0.25..1.5) {
                location.receiveSpeed(metres.toDouble(), at)
                onSpeed(metres.toDouble(), age)
            }
        }
    }
    private val compass = OnCarDataAvailableListener<Compass> { reading ->
        reading.orientations.ok()?.firstOrNull()?.let { location.receiveCompass(it.toDouble()) }
    }
    private val fix = OnCarDataAvailableListener<CarHardwareLocation> { reading -> reading.location.ok()?.let(location::receive) }

    fun start() {
        if (stops.isNotEmpty()) return
        val hardware = hardware ?: return
        val executor = carContext.mainExecutor
        stops = listOfNotNull(
            attempt({ hardware.carInfo.addSpeedListener(executor, speed) }) { hardware.carInfo.removeSpeedListener(speed) },
            attempt({ hardware.carSensors.addCompassListener(CarSensors.UPDATE_RATE_NORMAL, executor, compass) }) {
                hardware.carSensors.removeCompassListener(compass)
            },
            attempt({ hardware.carSensors.addCarHardwareLocationListener(CarSensors.UPDATE_RATE_FASTEST, executor, fix) }) {
                hardware.carSensors.removeCarHardwareLocationListener(fix)
            },
        )
    }

    fun stop() {
        stops.forEach { runCatching(it) }
        stops = emptyList()
    }

    /** A host without the permission or the sensor throws; that reading is then never asked for. */
    private fun attempt(add: () -> Unit, remove: () -> Unit): (() -> Unit)? = runCatching(add).map { remove }.getOrNull()
}

private fun <T> CarValue<T>.ok(): T? = value.takeIf { status == CarValue.STATUS_SUCCESS }
