package app.parchment.types

import kotlinx.serialization.Serializable

/** `GET /`. Mirrors `server/src/controllers/system/health.controller.ts`. */
@Serializable
data class Liveness(val status: String, val version: String)
