package app.parchment.stores.directions

import app.parchment.lib.directions.RoutingEngine
import app.parchment.services.integrations.RoutingEnginesService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The routing engines the server offers and the preferences each takes, for the preference controls. */
class RoutingEnginesStore(private val service: RoutingEnginesService) {
    private val state = MutableStateFlow<List<RoutingEngine>>(emptyList())
    val engines: StateFlow<List<RoutingEngine>> = state.asStateFlow()

    /** Keeps the last list when the server can't be reached. */
    suspend fun refresh() {
        try {
            state.value = service.engines()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}
