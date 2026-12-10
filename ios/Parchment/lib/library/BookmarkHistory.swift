import Foundation
import ParchmentKit

/// A bookmark as undo puts it back: its row and where it is filed (`bookmark-history.ts`).
nonisolated struct SavedState: Equatable, Sendable {
    var bookmark: Bookmark
    var collectionIds: [String]

    /// The server keeps a bookmark only while it is filed somewhere or is a frequent.
    var isKept: Bool { !collectionIds.isEmpty || bookmark.frequentType != nil }
}

nonisolated enum BookmarkHistory {
    /// A change from one state to another, in words: "Added X to Coffee" (`describeSavedChange`).
    static func describe(from: SavedState?, to: SavedState?, undoing: Bool, unnamed: String,
                         collectionNames: ([String]) -> String, t: (String, [String: String]) -> String) -> String {
        let name = (to ?? from)?.bookmark.name.nilIfEmpty ?? unnamed
        guard let to, to.isKept else { return t("history.removed", ["name": name]) }
        let added = to.collectionIds.filter { !(from?.collectionIds.contains($0) ?? false) }
        let removed = (from?.collectionIds ?? []).filter { !to.collectionIds.contains($0) }
        guard let from, from.isKept else {
            if undoing {
                return added.isEmpty ? t("history.putBack", ["name": name])
                    : t("history.putBackIn", ["name": name, "collection": collectionNames(added)])
            }
            return added.isEmpty ? t("history.saved", ["name": name])
                : t("history.savedTo", ["name": name, "collection": collectionNames(added)])
        }
        if !added.isEmpty {
            return t(undoing ? "history.putBackIn" : "history.addedTo", ["name": name, "collection": collectionNames(added)])
        }
        if !removed.isEmpty {
            return t("history.removedFrom", ["name": name, "collection": collectionNames(removed)])
        }
        return t(undoing ? "history.changedBack" : "history.updated", ["name": name])
    }
}

/// What a saved copy of a place records (`placeFields`, `bookmarkFields`), stamped once and never edited but the name.
nonisolated enum BookmarkFields {
    enum Problem: Equatable { case noExternalIds, noCoordinates }

    static func of(_ place: Place, name: String? = nil, categoryColor: String?) -> Result<[String: JSONValue], ProblemError> {
        guard !place.externalIds.isEmpty else { return .failure(ProblemError(problem: .noExternalIds)) }
        guard let center = place.geometry?.value.center else { return .failure(ProblemError(problem: .noCoordinates)) }
        var fields: [String: JSONValue] = [
            "externalIds": .object(place.externalIds.mapValues(JSONValue.string)),
            "name": .string(name?.nilIfEmpty ?? place.name?.value ?? ""),
            "lat": .number(center.lat), "lng": .number(center.lng),
            "iconColor": .string(ThemeColorMatch.closest(categoryColor).rawValue),
        ]
        if let address = place.address?.value.formatted { fields["address"] = .string(address) }
        if let icon = place.icon {
            fields["icon"] = .string(icon.icon)
            fields["iconPack"] = .string(icon.iconPack)
        }
        return .success(fields)
    }

    struct ProblemError: Error, Equatable { var problem: Problem }
}

/// `closestThemeColor`: an arbitrary colour snapped to the nearest picker colour.
nonisolated enum ThemeColorMatch {
    /// Hues of each colour's 500 shade (`themeColorHues`); parchment and ink go by saturation.
    static let hues: [(ThemeColor, Double)] = [
        (.compass, 31), (.coral, 40), (.amber, 60), (.peach, 75), (.citrine, 95), (.olive, 120), (.forest, 135), (.moss, 150),
        (.teal, 195), (.sky, 220), (.cobalt, 240), (.periwinkle, 260), (.indigo, 275), (.violet, 285), (.iris, 320), (.magenta, 340),
    ]

    static func closest(_ input: String?) -> ThemeColor {
        guard let input, !input.isEmpty, let hsl = parseColorToHSL(input) else { return .cobalt }
        if hsl.s < 8 { return .parchment }
        if hsl.s < 20 { return .ink }
        var best = ThemeColor.cobalt
        var bestDistance = Double.infinity
        for (color, hue) in hues {
            let diff = abs(hsl.h - hue)
            let distance = min(diff, 360 - diff)
            if distance < bestDistance {
                bestDistance = distance
                best = color
            }
        }
        return best
    }
}
