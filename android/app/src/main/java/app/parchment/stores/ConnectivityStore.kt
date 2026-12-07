package app.parchment.stores

import app.parchment.services.connectivity.ConnectivityService
import app.parchment.services.connectivity.ConnectivityStatus
import kotlinx.coroutines.flow.StateFlow

/** What views read about the network. */
class ConnectivityStore(service: ConnectivityService) {
    val status: StateFlow<ConnectivityStatus> = service.status
}
