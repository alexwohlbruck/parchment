package app.parchment.types

import kotlinx.serialization.Serializable

/** `WeatherData` from `server/src/types/integration/weather.types.ts`: temperatures in Celsius, wind in m/s. */
@Serializable
data class WeatherData(
    val locationName: String? = null,
    val temperature: Double? = null,
    val temperatureFeelsLike: Double? = null,
    val temperatureMin: Double? = null,
    val temperatureMax: Double? = null,
    val humidity: Double? = null,
    val pressure: Double? = null,
    val windSpeed: Double? = null,
    val windDirection: Double? = null,
    val cloudiness: Double? = null,
    val visibility: Double? = null,
    val condition: String = "",
    val conditionDescription: String = "",
    val conditionIcon: String = "",
    val airQuality: AirQuality? = null,
    val sunrise: String? = null,
    val sunset: String? = null,
)

@Serializable
data class AirQuality(
    val standard: String,
    val index: Double,
    val severity: Int,
    val dominant: String,
    val stationName: String? = null,
)
