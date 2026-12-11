package app.parchment.stores.weather

import app.parchment.lib.weather.WEATHER_MIN_ZOOM
import app.parchment.lib.weather.WeatherTaken
import app.parchment.lib.weather.shouldFetchWeather
import app.parchment.services.weather.WeatherService
import app.parchment.types.Coordinates
import app.parchment.types.WeatherData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The reading at the map's centre, as `weather.service.ts` keeps it: refetched only when the map has moved far or the
 * reading has aged, cleared below zoom 9, hidden on a failed request.
 */
class WeatherStore(private val service: WeatherService) {
    data class State(val weather: WeatherData? = null, val loading: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var cached: Pair<WeatherData, WeatherTaken>? = null

    /** The camera came to rest here. Cancelling the caller drops the answer. */
    suspend fun update(center: Coordinates, zoom: Double, nowMs: Long = System.currentTimeMillis()) {
        if (zoom < WEATHER_MIN_ZOOM) {
            _state.value = State()
            return
        }
        if (!shouldFetchWeather(cached?.second, center, zoom, nowMs)) {
            _state.value = State(cached?.first)
            return
        }
        _state.value = _state.value.copy(loading = true)
        try {
            val data = service.weather(center)
            cached = data to WeatherTaken(center, nowMs)
            _state.value = State(data)
        } catch (cancelled: CancellationException) {
            _state.value = _state.value.copy(loading = false)
            throw cancelled
        } catch (_: Exception) {
            _state.value = State()
        }
    }
}
