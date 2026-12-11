import Foundation

/// `preset-tags.ts`, `lifecycle.ts` and `tag-diff.ts`: how a feature's tags change with its type, when it closes, and
/// what changed.
nonisolated enum TagEdits {
    /// Swaps a feature from one preset to another: the old type's tags and any chain go, the new type's come in, and
    /// everything else stays. Wildcard values describe a match, so they're never written or removed.
    static func retag(_ tags: [String: String], from: PresetSummary?, to: PresetSummary) -> [String: String] {
        var next = tags
        if let from, from.id != to.id {
            for key in next.keys where key == "brand" || key.hasPrefix("brand:") { next[key] = nil }
            for (key, value) in presetTags(from) where value != "*" && next[key] == value { next[key] = nil }
        }
        for (key, value) in presetTags(to) where value != "*" { next[key] = value }
        return next
    }

    private static func presetTags(_ preset: PresetSummary) -> [String: String] {
        preset.tags.merging(preset.addTags ?? [:]) { _, added in added }
    }

    private static let businessKeys = ["amenity", "shop", "office", "craft", "leisure", "tourism", "healthcare", "club"]
    private static let keptKeys: Set<String> = ["building", "level", "height", "min_height", "layer", "area", "indoor", "entrance", "note", "fixme"]
    private static let keptPrefixes = ["addr:", "building:", "roof:", "level:"]

    /// Whether the feature is something that can close, rather than a building or a bench.
    static func isBusiness(_ tags: [String: String]) -> Bool {
        businessKeys.contains { tags[$0]?.isEmpty == false }
    }

    /// OSM's lifecycle convention for a business that has closed: its type moves under `disused:`, what described the
    /// business goes, and the premises stay.
    static func markClosed(_ tags: [String: String], checkDate: String) -> [String: String] {
        var next: [String: String] = [:]
        for (key, value) in tags {
            if businessKeys.contains(key) {
                next["disused:\(key)"] = value
            } else if keptKeys.contains(key) || keptPrefixes.contains(where: key.hasPrefix) || key.hasPrefix("disused:") {
                next[key] = value
            }
        }
        var oldNames: [String] = []
        for name in [tags["old_name"], tags["name"]].compactMap({ $0 }) where !name.isEmpty && !oldNames.contains(name) {
            oldNames.append(name)
        }
        if !oldNames.isEmpty { next["old_name"] = oldNames.joined(separator: ";") }
        next["check_date"] = checkDate
        return next
    }

    /// Today as `YYYY-MM-DD` in the user's time zone, the web's `sv-SE` date.
    static func today(_ date: Date = .now) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    static func diff(_ from: [String: String], _ to: [String: String]) -> [TagChange] {
        Set(from.keys).union(to.keys).sorted()
            .filter { from[$0] != to[$0] }
            .map { TagChange(key: $0, from: from[$0], to: to[$0]) }
    }
}
