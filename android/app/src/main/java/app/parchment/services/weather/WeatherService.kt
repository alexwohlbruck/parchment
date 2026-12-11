package app.parchment.services.weather

import app.parchment.lib.api.ApiClient
import app.parchment.types.Coordinates
import app.parchment.types.WeatherData
import java.util.Locale

/** `GET /weather`: current conditions and air quality at a point, described in the app's language. */
class WeatherService(private val api: ApiClient) {
    suspend fun weather(at: Coordinates): WeatherData {
        val lang = Locale.getDefault().language
        return api.get("/weather?lat=${at.lat.plain()}&lng=${at.lng.plain()}&lang=$lang")
    }

    private fun Double.plain() = String.format(Locale.ROOT, "%.5f", this)
}
