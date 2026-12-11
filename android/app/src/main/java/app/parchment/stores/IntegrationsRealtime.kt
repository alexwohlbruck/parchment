package app.parchment.stores

import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The web's integrations-realtime.ts. Degraded and recovered wait for Integrations settings. */
class IntegrationsRealtime(private val layers: LayersStore, private val scope: CoroutineScope) : RealtimeOwner {
    override val owner = "integrations"

    override fun handlers(): Map<String, RealtimeHandler> = mapOf(
        "integration:updated" to { _ -> refetch() },
        RealtimeEvents.RECONNECTED to { _ -> refetch() },
    )

    private fun refetch() {
        scope.launch {
            try {
                layers.refreshConfiguredIntegrations()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }
}
