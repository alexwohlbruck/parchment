package app.parchment.services.auth

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.segment
import app.parchment.types.AccessTokenSummary
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** API keys and connected apps, as the web's `access-token.service.ts`. */
interface AccessTokenService {
    suspend fun list(): List<AccessTokenSummary>
    suspend fun create(request: AccessTokenCreate): AccessTokenSummary
    suspend fun revoke(id: String)
}

/** [expiresInDays] null never expires, and is sent as `null`. */
data class AccessTokenCreate(val name: String, val scopes: List<String>, val expiresInDays: Int?, val unlimited: Boolean) {
    fun toJson(): String = buildJsonObject {
        put("name", name)
        put("scopes", JsonArray(scopes.map(::JsonPrimitive)))
        put("expiresInDays", expiresInDays?.let(::JsonPrimitive) ?: JsonNull)
        if (unlimited) put("unlimited", true)
    }.toString()
}

class LiveAccessTokenService(private val api: ApiClient) : AccessTokenService {
    override suspend fun list(): List<AccessTokenSummary> = api.get("auth/tokens")
    override suspend fun create(request: AccessTokenCreate): AccessTokenSummary = api.post("auth/tokens", request.toJson())
    override suspend fun revoke(id: String) {
        api.send("DELETE", "auth/tokens/${segment(id)}")
    }
}
