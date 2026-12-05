package app.parchment.lib.identity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

object PasskeyResponse {
    /**
     * A Credential Manager response, ready to verify: the PRF output is secret key material
     * and stays on the device, like the web's `withoutPrfOutput`.
     */
    fun forServer(responseJson: String): String {
        val response = Json.parseToJsonElement(responseJson).jsonObject
        val extensions = response["clientExtensionResults"] as? JsonObject
        val prf = extensions?.get("prf") as? JsonObject
        val cleaned = buildMap {
            putAll(response)
            if (prf != null) put("clientExtensionResults", JsonObject(extensions + ("prf" to JsonObject(prf - "results"))))
            if ("clientExtensionResults" !in response) put("clientExtensionResults", JsonObject(emptyMap()))
            if ("authenticatorAttachment" !in response) put("authenticatorAttachment", JsonPrimitive(PLATFORM))
        }
        return JsonObject(cleaned).toString()
    }

    private const val PLATFORM = "platform"
}
