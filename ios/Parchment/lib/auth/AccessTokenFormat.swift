import Foundation
import ParchmentKit

/// The second line of a key or connected app (`usageText` in `AccessTokenList.vue`).
enum AccessTokenFormat {
    static func usage(_ token: AccessTokenSummary, now: Date = .now, translate: (String, [String: Any]) -> String = { t($0, $1) }) -> String {
        let scopes = token.scopes.map { translate("settings.auth.scopes.\($0).title", [:]) }.joined(separator: ", ")
        let used = token.lastUsedAt.flatMap(ISODate.parse).map {
            translate("settings.auth.tokens.lastUsed", ["when": RelativeDateTimeFormatter().localizedString(for: $0, relativeTo: now)])
        } ?? translate("settings.auth.tokens.neverUsed", [:])
        let expiry = token.expiresAt.flatMap(ISODate.parse).map {
            translate("settings.auth.tokens.expires", ["date": $0.formatted(date: .abbreviated, time: .omitted)])
        } ?? translate("settings.auth.tokens.neverExpires", [:])
        var parts = [scopes, used, expiry]
        if token.unlimited { parts.insert(translate("settings.auth.tokens.unlimited", [:]), at: 0) }
        return parts.joined(separator: " · ")
    }

    static func canSubmit(name: String, scopes: Set<String>) -> Bool {
        !name.trimmed.isEmpty && !scopes.isEmpty
    }
}

