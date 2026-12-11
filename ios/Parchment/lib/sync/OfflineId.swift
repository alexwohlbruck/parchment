import Foundation

/// Ids for rows created offline, before the server has given them one (`lib/sync/offline-id.ts`).
nonisolated enum OfflineId {
    static let prefix = "offline-"

    static func make() -> String {
        prefix + UUID().uuidString.lowercased()
    }

    static func isOffline(_ id: String) -> Bool {
        id.hasPrefix(prefix)
    }
}
