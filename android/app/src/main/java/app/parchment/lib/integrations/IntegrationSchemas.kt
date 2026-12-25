package app.parchment.lib.integrations

import java.net.URI

/** One field of an integration's config form, ported from the web's `config-schemas.ts`. */
data class IntegrationField(
    val key: String,
    val kind: Kind,
    val required: Boolean = true,
    val defaultValue: String? = null,
    val httpsOnly: Boolean = false,
    /** The `settings.integrations.fields.<labelKey>` copy, when it differs from the key. */
    val labelKey: String? = null,
    val options: List<String> = emptyList(),
) {
    enum class Kind { Text, Url, Secret, Choice, Model }

    val copyKey: String get() = "settings.integrations.fields.${labelKey ?: key}"
}

enum class IntegrationFieldError(val key: String) {
    Required("required"), Url("url"), Https("https"), HostOrKey("hostOrKey");

    val copyKey: String get() = "settings.integrations.validation.$key"
}

object IntegrationSchemas {
    private fun text(key: String, required: Boolean = true) = IntegrationField(key, IntegrationField.Kind.Text, required)
    private fun secret(key: String, required: Boolean = true, label: String? = null) =
        IntegrationField(key, IntegrationField.Kind.Secret, required, labelKey = label)
    private fun url(key: String, required: Boolean = true, default: String? = null, https: Boolean = false) =
        IntegrationField(key, IntegrationField.Kind.Url, required, default, https)

    val fields: Map<String, List<IntegrationField>> = mapOf(
        "apiKeySchema" to listOf(secret("apiKey")),
        "firmsMapKeySchema" to listOf(secret("apiKey", label = "mapKey")),
        "esriSchema" to listOf(secret("apiKey")),
        "hostConfigSchema" to listOf(url("host"), secret("apiKey")),
        "oauthConfigSchema" to listOf(text("clientId"), secret("clientSecret")),
        "openstreetmapSystemSchema" to listOf(
            IntegrationField("server", IntegrationField.Kind.Choice, defaultValue = "production", options = listOf("production", "sandbox", "custom")),
            url("customServerUrl", required = false), text("clientId"), secret("clientSecret", required = false), url("redirectUri", required = false),
        ),
        "serpapiSchema" to listOf(secret("apiKey")),
        "liteapiSchema" to listOf(secret("apiKey"), url("whitelabelUrl", https = true)),
        "openrouterSchema" to listOf(
            secret("apiKey"),
            IntegrationField("model", IntegrationField.Kind.Model, required = false),
            IntegrationField(
                "reasoningEffort", IntegrationField.Kind.Choice, required = false, defaultValue = "minimal",
                options = listOf("minimal", "low", "medium", "high"),
            ),
        ),
        "quackbackSchema" to listOf(secret("widgetSecret", required = false), url("url"), secret("apiKey")),
        "nominatimSchema" to listOf(url("host", default = "https://nominatim.openstreetmap.org")),
        "overpassSchema" to listOf(url("host", default = "https://overpass-api.de/api/interpreter")),
        "googleMapsSchema" to listOf(secret("apiKey")),
        "foursquareSchema" to listOf(secret("apiKey")),
        "peliasSchema" to listOf(url("host")),
        "mapboxSchema" to listOf(secret("accessToken")),
        "valhallaSchema" to listOf(url("host")),
        "graphhopperSchema" to listOf(url("host", required = false, default = "https://graphhopper.com/api/1"), secret("apiKey", required = false)),
        "mapillarySchema" to listOf(secret("accessToken")),
        "transitlandSchema" to listOf(secret("apiKey")),
        "geoapifySchema" to listOf(secret("apiKey")),
        "mangroveSchema" to listOf(text("signerClientId", required = false)),
        "barrelmanSchema" to listOf(
            url("host", default = "https://api.barrelman.dev"), secret("apiKey", required = false),
            url("routingHost", required = false), secret("routingApiKey", required = false),
        ),
        "axiomSchema" to listOf(url("endpoint", required = false, default = "https://api.axiom.co"), secret("apiToken"), text("dataset")),
        "dawarichSchema" to listOf(url("url"), secret("apiToken")),
    )

    /** The fields a form shows for these values: OSM's custom server URL only with the Custom server. */
    fun visibleFields(schema: String, values: Map<String, String>) =
        fields[schema].orEmpty().filter { it.key != "customServerUrl" || values["server"] == "custom" }

    /** A new form's values: each field's default, and OSM's redirect URI on this server. */
    fun defaults(schema: String, server: String?): Map<String, String> = buildMap {
        fields[schema].orEmpty().forEach { field -> field.defaultValue?.let { put(field.key, it) } }
        if (schema == "openstreetmapSystemSchema" && server != null) put("redirectUri", redirectUri(server))
    }

    /** OSM needs an https redirect URI, even for a local server. */
    fun redirectUri(server: String) = server.replaceFirst(Regex("^http://"), "https://").trimEnd('/') + "/integrations/osm/callback"

    /** Each visible field's error, empty when the form can be tested and saved. */
    fun errors(schema: String, values: Map<String, String>): Map<String, IntegrationFieldError> = buildMap {
        for (field in visibleFields(schema, values)) {
            val value = values[field.key]?.trim().orEmpty()
            val required = field.required || (field.key == "customServerUrl" && values["server"] == "custom")
            if (value.isEmpty()) {
                if (required && field.kind != IntegrationField.Kind.Choice) put(field.key, IntegrationFieldError.Required)
                continue
            }
            if (field.kind == IntegrationField.Kind.Url) {
                when {
                    !isUrl(value) -> put(field.key, IntegrationFieldError.Url)
                    field.httpsOnly && !value.lowercase().startsWith("https://") -> put(field.key, IntegrationFieldError.Https)
                }
            }
        }
        if (schema == "graphhopperSchema" && values["host"].isNullOrBlank() && values["apiKey"].isNullOrBlank()) put("host", IntegrationFieldError.HostOrKey)
    }

    fun isUrl(text: String): Boolean = runCatching {
        val uri = URI(text)
        uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrEmpty()
    }.getOrDefault(false)

    /** The values sent to the server: trimmed, without empty optional ones or hidden fields. */
    fun payload(schema: String, values: Map<String, String>): Map<String, String> =
        visibleFields(schema, values).mapNotNull { field -> values[field.key]?.trim()?.takeIf { it.isNotEmpty() }?.let { field.key to it } }.toMap()
}
