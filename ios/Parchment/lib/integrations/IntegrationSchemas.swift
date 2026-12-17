import Foundation
import ParchmentKit

/// One field of an integration's config form, ported from the web's `config-schemas.ts`.
nonisolated struct IntegrationField: Hashable, Sendable {
    enum Kind: Hashable, Sendable { case text, url, secret, choice([String]), model }

    let key: String
    let kind: Kind
    var required = true
    var defaultValue: String?
    var httpsOnly = false
    /// The `settings.integrations.fields.<labelKey>` copy, when it differs from the key.
    var labelKey: String?

    var copyKey: String { "settings.integrations.fields.\(labelKey ?? key)" }
}

nonisolated enum IntegrationFieldError: String, Equatable, Sendable {
    case required, url, https, hostOrKey

    var copyKey: String { "settings.integrations.validation.\(rawValue)" }
}

nonisolated enum IntegrationSchemas {
    private static func text(_ key: String, required: Bool = true, label: String? = nil) -> IntegrationField {
        IntegrationField(key: key, kind: .text, required: required, labelKey: label)
    }

    private static func secret(_ key: String, required: Bool = true, label: String? = nil) -> IntegrationField {
        IntegrationField(key: key, kind: .secret, required: required, labelKey: label)
    }

    private static func url(_ key: String, required: Bool = true, default value: String? = nil, https: Bool = false) -> IntegrationField {
        IntegrationField(key: key, kind: .url, required: required, defaultValue: value, httpsOnly: https)
    }

    static let fields: [String: [IntegrationField]] = [
        "apiKeySchema": [secret("apiKey")],
        "firmsMapKeySchema": [secret("apiKey", label: "mapKey")],
        "esriSchema": [secret("apiKey")],
        "hostConfigSchema": [url("host"), secret("apiKey")],
        "oauthConfigSchema": [text("clientId"), secret("clientSecret")],
        "openstreetmapSystemSchema": [
            IntegrationField(key: "server", kind: .choice(["production", "sandbox", "custom"]), defaultValue: "production"),
            url("customServerUrl", required: false), text("clientId"), secret("clientSecret", required: false), url("redirectUri", required: false),
        ],
        "serpapiSchema": [secret("apiKey")],
        "liteapiSchema": [secret("apiKey"), url("whitelabelUrl", https: true)],
        "openrouterSchema": [
            secret("apiKey"), IntegrationField(key: "model", kind: .model, required: false),
            IntegrationField(key: "reasoningEffort", kind: .choice(["minimal", "low", "medium", "high"]), required: false, defaultValue: "minimal"),
        ],
        "quackbackSchema": [secret("widgetSecret", required: false), url("url"), secret("apiKey")],
        "nominatimSchema": [url("host", default: "https://nominatim.openstreetmap.org")],
        "overpassSchema": [url("host", default: "https://overpass-api.de/api/interpreter")],
        "googleMapsSchema": [secret("apiKey")],
        "foursquareSchema": [secret("apiKey")],
        "peliasSchema": [url("host")],
        "mapboxSchema": [secret("accessToken")],
        "valhallaSchema": [url("host")],
        "graphhopperSchema": [url("host", required: false, default: "https://graphhopper.com/api/1"), secret("apiKey", required: false)],
        "mapillarySchema": [secret("accessToken")],
        "transitlandSchema": [secret("apiKey")],
        "geoapifySchema": [secret("apiKey")],
        "wikidataSchema": [], "wikipediaSchema": [], "wikimediaSchema": [], "openstreetmapOAuthSchema": [],
        "mangroveSchema": [text("signerClientId", required: false)],
        "barrelmanSchema": [
            url("host", default: "https://api.barrelman.dev"), secret("apiKey", required: false),
            url("routingHost", required: false), secret("routingApiKey", required: false),
        ],
        "axiomSchema": [url("endpoint", required: false, default: "https://api.axiom.co"), secret("apiToken"), text("dataset")],
        "dawarichSchema": [url("url"), secret("apiToken")],
    ]

    /// The fields a form shows for these values: OSM's custom server URL only with the Custom server.
    static func visibleFields(_ schema: String, values: [String: String]) -> [IntegrationField] {
        (fields[schema] ?? []).filter { $0.key != "customServerUrl" || values["server"] == "custom" }
    }

    /// A new form's values: each field's default.
    static func defaults(_ schema: String, server: URL?) -> [String: String] {
        var values: [String: String] = [:]
        for field in fields[schema] ?? [] { if let value = field.defaultValue { values[field.key] = value } }
        if schema == "openstreetmapSystemSchema", let server {
            values["redirectUri"] = redirectUri(server: server)
        }
        return values
    }

    /// OSM needs an https redirect URI, even for a local server.
    static func redirectUri(server: URL) -> String {
        var base = server.absoluteString
        if base.hasPrefix("http://") { base = "https://" + base.dropFirst("http://".count) }
        if base.hasSuffix("/") { base.removeLast() }
        return base + "/integrations/osm/callback"
    }

    /// Each visible field's error, empty when the form can be tested and saved.
    static func errors(_ schema: String, values: [String: String]) -> [String: IntegrationFieldError] {
        var errors: [String: IntegrationFieldError] = [:]
        for field in visibleFields(schema, values: values) {
            let value = values[field.key]?.trimmed ?? ""
            let required = field.required || (field.key == "customServerUrl" && values["server"] == "custom")
            if value.isEmpty {
                if required, case .choice = field.kind {} else if required { errors[field.key] = .required }
                continue
            }
            if case .url = field.kind {
                if !isURL(value) { errors[field.key] = .url } else if field.httpsOnly, !value.lowercased().hasPrefix("https://") { errors[field.key] = .https }
            }
        }
        if schema == "graphhopperSchema", (values["host"]?.trimmed ?? "").isEmpty, (values["apiKey"]?.trimmed ?? "").isEmpty {
            errors["host"] = .hostOrKey
        }
        return errors
    }

    static func isURL(_ text: String) -> Bool {
        guard let url = URL(string: text), let scheme = url.scheme?.lowercased(), ["http", "https"].contains(scheme) else { return false }
        return !(url.host() ?? "").isEmpty
    }

    /// The values sent to the server: trimmed, without empty optional ones or hidden fields.
    static func payload(_ schema: String, values: [String: String]) -> [String: String] {
        var payload: [String: String] = [:]
        for field in visibleFields(schema, values: values) {
            let value = values[field.key]?.trimmed ?? ""
            if !value.isEmpty { payload[field.key] = value }
        }
        return payload
    }
}
