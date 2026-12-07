package app.parchment.services.realtime

import app.parchment.lib.api.ApiClient
import kotlinx.serialization.Serializable

@Serializable
private data class RealtimeTicket(val ticket: String, val expiresAt: Long = 0)

/** `POST /realtime/ticket`: single use, 30 s. Minted right before each open, never ahead. */
suspend fun ApiClient.mintRealtimeTicket(server: String): String = post<RealtimeTicket>("realtime/ticket", server = server).ticket
