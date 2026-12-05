package app.parchment.services.system

import app.parchment.lib.api.ApiClient
import app.parchment.types.Liveness

class HealthService(private val api: ApiClient) {
    /** The server's unauthenticated liveness check, `GET /`. */
    suspend fun liveness(server: String): Liveness = api.get("/", server, timeoutMs = 5_000)
}
