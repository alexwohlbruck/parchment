import Foundation

/// `useTagUpgrades.ts` and `QuickEditForm.vue`'s upgrade handling: which suggestion shows, and declining a chain.
nonisolated enum TagUpgrades {
    /// The suggestion to offer: one with changes the user hasn't ignored.
    static func shown(_ upgrade: TagUpgrade?, ignored: Set<String>) -> TagUpgrade? {
        guard let upgrade, !upgrade.changes.isEmpty, !ignored.contains(signature(upgrade)) else { return nil }
        return upgrade
    }

    static func signature(_ upgrade: TagUpgrade) -> String {
        upgrade.changes.map { "\($0.key)=\($0.from ?? "")>\($0.to ?? "")" }.joined(separator: "\n")
    }

    /// `not:brand:wikidata` with the declined chain added, so the suggestion stops matching it.
    static func declining(_ wikidata: String, tags: [String: String]) -> String {
        let declined = tags["not:brand:wikidata"].map { $0.split(separator: ";", omittingEmptySubsequences: false).map(String.init) } ?? []
        return (declined + [wikidata]).joined(separator: ";")
    }
}
